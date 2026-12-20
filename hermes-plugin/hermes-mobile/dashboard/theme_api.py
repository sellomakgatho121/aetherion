"""Theme catalog for the Hermes mobile dashboard.

Mounted on the same router as ``dashboard/plugin_api.py`` at
``/api/plugins/hermes-mobile/themes``.

GET  /api/plugins/hermes-mobile/themes?profile=        list built-in + user skins
POST /api/plugins/hermes-mobile/themes/install         install one skin from the pinned pack

Built-ins come from Hermes's own skin engine (``hermes_cli.skin_engine``) so colors are the
merged values Hermes actually renders. User skins live in the selected profile's
``<profile-home>/skins/`` and are installed from the pinned MIT pack
``bchop-studio/hermes-skins-pack`` at commit ``e559b8d3082857a6e6788a8302812166629c2eef``
via jsdelivr. The pack URL is built by the server from a validated id; callers can never
supply an arbitrary URL.
"""

from __future__ import annotations

import logging
import os
import re
import secrets
import socket
import stat
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Optional
from urllib.parse import urlsplit

from fastapi import APIRouter, HTTPException
from pydantic import BaseModel

router = APIRouter()
_log = logging.getLogger(__name__)

# Pinned Hermes skins pack (MIT). The server builds the URL; callers supply only a validated id.
_SKINS_PACK_COMMIT = "e559b8d3082857a6e6788a8302812166629c2eef"
_SKINS_PACK_REPO = "bchop-studio/hermes-skins-pack"
_SKINS_PACK_BASE = (
    f"https://cdn.jsdelivr.net/gh/{_SKINS_PACK_REPO}@{_SKINS_PACK_COMMIT}/skins"
)
_SKINS_PACK_PATH_PREFIX = f"/gh/{_SKINS_PACK_REPO}@{_SKINS_PACK_COMMIT}/skins/"
_SKINS_PACK_HOST = "cdn.jsdelivr.net"

_ID_RE = re.compile(r"[a-z0-9][a-z0-9-]{0,63}")
_PROFILE_NAME = re.compile(r"[a-z0-9][a-z0-9_-]{0,63}")
_HEX_COLOR = re.compile(r"#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})")
_MAX_BODY = 128 * 1024  # bounded response: 128 KiB
_MAX_SKIN_FILES = 200  # bounded listing: how many skin files one request reads
_MAX_SKIN_FILE_BYTES = 64 * 1024  # bounded listing: one skin file
_MAX_SKIN_TOTAL_BYTES = 512 * 1024  # bounded listing: all skin files together
_MAX_YAML_ITEMS = 500  # bounded parse: aliases and nested maps must not expand a small file hugely
_MAX_YAML_CHARS = 128 * 1024
_MAX_YAML_DEPTH = 8
_TIMEOUT = 20  # seconds
_INSTALL_LOCK = threading.Lock()


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    """The pinned pack URL must answer with the pack itself: never follow a redirect."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):  # noqa: D102
        return None


_OPENER = urllib.request.build_opener(_NoRedirect)

# ── Top-level keys the YAML skin file may declare.
# The pinned MIT pack uses: name, description, colors, branding, tool_prefix,
# light_colors, dark_colors. Everything else (customCSS, banner_logo/banner_hero,
# spinner, etc.) is rejected with a clear 400.
_SKIN_TOPLEVEL_KEYS = {
    "name",
    "description",
    "colors",
    "branding",
    "tool_prefix",
    "light_colors",
    "dark_colors",
}

# Whitelisted nested value types (prevent arbitrary objects).
_SKIN_VALUE_VALIDATORS = {
    "name":        lambda v: isinstance(v, str),
    "description": lambda v: isinstance(v, str),
    "colors":      lambda v: isinstance(v, dict),
    "branding":    lambda v: isinstance(v, dict),
    "tool_prefix": lambda v: isinstance(v, str),
    "light_colors":lambda v: isinstance(v, dict),
    "dark_colors": lambda v: isinstance(v, dict),
}


class InstallBody(BaseModel):
    id: str


# ── profile home (same convention as plugin_api._home) ──────────────────────

def _profile_home(profile: Optional[str]) -> Path:
    """The selected profile's Hermes home, failing closed on a bad or missing profile."""
    from hermes_constants import get_hermes_home

    base = Path(get_hermes_home())
    root = base.parent.parent if base.parent.name == "profiles" else base
    if not profile or profile == "default":
        return root
    if not _PROFILE_NAME.fullmatch(profile):
        raise HTTPException(status_code=400, detail="bad profile")
    profiles = os.path.normpath(root / "profiles")
    home_path = os.path.normpath(os.path.join(profiles, profile))
    if not home_path.startswith(profiles + os.sep):
        raise HTTPException(status_code=400, detail="bad profile")
    home = Path(home_path)
    if not home.is_dir():
        raise HTTPException(status_code=404, detail="profile not found")
    return home


# ── Hermes skin engine (lazily: only the running Hermes process has it) ─────

def _skin_engine():
    """(skin_engine module, hermes_yaml module) from the running Hermes, or 503."""
    try:
        from hermes_cli import skin_engine
    except Exception as e:  # Hermes older than this feature, or not present
        raise HTTPException(status_code=503, detail=f"Hermes skin engine unavailable: {type(e).__name__}")
    try:
        import hermes_yaml
    except Exception as e:  # noqa: BLE001
        raise HTTPException(status_code=503, detail=f"hermes_yaml unavailable: {type(e).__name__}")
    return skin_engine, hermes_yaml


def _bounded_yaml(value, depth: int = 0) -> int:
    """Bound what YAML aliases/anchors can expand to before walking the parsed skin."""
    if depth > _MAX_YAML_DEPTH:
        raise HTTPException(status_code=400, detail="skin is too deeply nested")
    if isinstance(value, str):
        if len(value) > _MAX_YAML_CHARS:
            raise HTTPException(status_code=400, detail="skin string is too long")
        return 1
    if isinstance(value, dict) or isinstance(value, (list, tuple)):
        items = value.values() if isinstance(value, dict) else value
        if isinstance(value, dict) and any(not isinstance(k, str) for k in value):
            raise HTTPException(status_code=400, detail="skin map keys must be strings")
        if len(value) > _MAX_YAML_ITEMS:
            raise HTTPException(status_code=400, detail="skin has too many entries")
        total = 1
        for item in items:
            total += _bounded_yaml(item, depth + 1)
            if total > _MAX_YAML_ITEMS:
                raise HTTPException(status_code=400, detail="skin expands to too many entries")
        return total
    if value is None or isinstance(value, (bool, int, float)):
        return 1
    raise HTTPException(status_code=400, detail="skin has an unsupported value type")


def _validate_skin_data(data: dict) -> None:
    """Validate that skin YAML data only uses approved top-level keys and value types."""
    for key in data:
        if not isinstance(key, str):
            raise HTTPException(status_code=400, detail="skin keys must be strings")
    extra = set(data) - _SKIN_TOPLEVEL_KEYS
    if extra:
        raise HTTPException(status_code=400, detail=f"unsupported skin fields: {', '.join(sorted(extra))}")
    for key, value in data.items():
        validator = _SKIN_VALUE_VALIDATORS.get(key)
        if validator is None:
            raise HTTPException(status_code=400, detail=f"no validator for skin field {key!r}")
        if not validator(value):
            expected_types = {
                "name": "string",
                "description": "string",
                "colors": "dict of string->hex",
                "branding": "dict of string->string",
                "tool_prefix": "string",
                "light_colors": "dict of string->hex",
                "dark_colors": "dict of string->hex",
            }
            raise HTTPException(
                status_code=400,
                detail=f"skin field {key!r} has invalid type; expected {expected_types[key]}",
            )
    # Nested values: colours are hex strings, branding values are plain strings.
    for key in ("colors", "light_colors", "dark_colors"):
        section = data.get(key)
        if isinstance(section, dict):
            for name, colour in section.items():
                if not isinstance(name, str):
                    raise HTTPException(status_code=400, detail="color name must be a string")
                if not isinstance(colour, str) or not _HEX_COLOR.fullmatch(colour):
                    raise HTTPException(status_code=400, detail=f"color {name!r} is not a hex string")
    branding = data.get("branding")
    if isinstance(branding, dict):
        for name, value in branding.items():
            if not isinstance(name, str) or not isinstance(value, str):
                raise HTTPException(status_code=400, detail=f"branding value {name!r} is not a string")


def _merged_colors(skin_engine, data: dict) -> dict:
    """Colors the way Hermes resolves them: built-in defaults merged with the skin's colors."""
    try:
        return dict(skin_engine._build_skin_config(data).colors)  # Hermes's own merge
    except Exception:
        pass
    out = {}
    try:
        out = dict((skin_engine._BUILTIN_SKINS or {}).get("default", {}).get("colors", {}))
    except Exception:
        out = {}
    colors = data.get("colors")
    if isinstance(colors, dict):
        for key, value in colors.items():
            out[str(key)] = str(value)
    return out


# ── routes ──────────────────────────────────────────────────────────────────

def _skins_dir(home: Path, create: bool = False) -> Path:
    """The profile's real skins directory: never follow a symlink out of the profile."""
    skins = home / "skins"
    if skins.is_symlink():  # reject before mkdir: a dangling link would raise the wrong error
        raise HTTPException(status_code=400, detail="skins directory is outside the profile")
    if create and not skins.exists():
        skins.mkdir(parents=True, exist_ok=True)
    if skins.is_symlink() or (skins.exists() and not skins.resolve().is_relative_to(home.resolve())):
        raise HTTPException(status_code=400, detail="skins directory is outside the profile")
    return skins


def _read_at(name: str, limit: int, dir_fd: int | None = None) -> str:
    """Read a regular file relative to an open directory fd, bounded by bytes."""
    fd = os.open(name, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK, dir_fd=dir_fd)
    try:
        if not stat.S_ISREG(os.fstat(fd).st_mode):
            raise ValueError("not a regular file")
        os.set_blocking(fd, True)  # only after the fstat: opening a FIFO must never block
        raw = os.read(fd, limit + 1)
        if len(raw) > limit:
            raise ValueError("file exceeds the size cap")
        return raw.decode("utf-8")
    finally:
        os.close(fd)


def _read_regular(path: Path, limit: int) -> str:
    return _read_at(str(path), limit)


def _profile_active_skin(home: Path, yaml_mod) -> str:
    """The profile's own active skin name: ``display.skin`` in its config.yaml.

    The dashboard process may hold another profile's active skin, so the profile's
    own config is the only per-profile source of truth. Anything unreadable means
    ``default`` (the Hermes built-in).
    """
    try:
        config_path = home / "config.yaml"
        if config_path.is_symlink() or not config_path.is_file():  # a FIFO must never be read here
            return "default"
        data = yaml_mod.safe_load(_read_regular(config_path, _MAX_SKIN_FILE_BYTES))
    except Exception:
        return "default"
    if not isinstance(data, dict):
        return "default"
    display = data.get("display")
    if not isinstance(display, dict):
        return "default"
    skin = display.get("skin")
    if isinstance(skin, str) and skin.strip():
        return skin.strip()
    return "default"


@router.get("/themes")
async def list_themes(profile: Optional[str] = None):
    """Built-in skins (from Hermes's skin engine) plus user skins in the profile's skins dir."""
    home = _profile_home(profile)  # validates the profile; raises 400/404 before touching Hermes
    skin_engine, yaml_mod = _skin_engine()

    active = _profile_active_skin(home, yaml_mod)

    skins: list[dict] = []
    builtin_names: set[str] = set()

    builtins = getattr(skin_engine, "_BUILTIN_SKINS", {}) or {}
    for name, data in builtins.items():
        builtin_names.add(name)
        skins.append(_theme_entry(name, data, skin_engine, "builtin"))

    skins_dir = _skins_dir(home)
    if skins_dir.is_dir():
        # Pin the directory with an fd: a symlink swapped in after _skins_dir cannot
        # redirect the scan or the reads that follow.
        dir_fd = os.open(skins_dir, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
        names: list[str] = []
        try:
            with os.scandir(dir_fd) as entries:
                for entry in entries:
                    if len(names) >= _MAX_SKIN_FILES:
                        break
                    if entry.name.endswith(".yaml") and entry.is_file(follow_symlinks=False):
                        names.append(entry.name)
        finally:
            os.close(dir_fd)
        total = 0
        for name in sorted(names):
            skin_id = Path(name).stem
            try:
                dir_fd = os.open(skins_dir, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
                try:
                    st = os.stat(name, dir_fd=dir_fd, follow_symlinks=False)
                    if not stat.S_ISREG(st.st_mode):
                        continue  # no links, FIFOs or devices
                    if st.st_size > _MAX_SKIN_FILE_BYTES or total + st.st_size > _MAX_SKIN_TOTAL_BYTES:
                        continue  # skip this file; smaller ones after it still count
                    total += st.st_size
                    data = yaml_mod.safe_load(_read_at(name, _MAX_SKIN_FILE_BYTES, dir_fd=dir_fd))
                finally:
                    os.close(dir_fd)
                if not isinstance(data, dict):
                    continue
                _bounded_yaml(data)
                _validate_skin_data(data)
            except Exception:
                continue  # a broken or unsupported user skin file is skipped, not fatal
            # Hermes loads a user skin by FILE NAME, so the id is the file stem.
            if skin_id in builtin_names:  # user skins never shadow built-ins
                continue
            skins.append(_theme_entry(skin_id, data, skin_engine, "user"))

    return {"active": active, "skins": skins}


def _theme_entry(skin_id: str, data: dict, skin_engine, source: str) -> dict:
    display_name = data.get("name")
    if not isinstance(display_name, str) or not display_name.strip():
        display_name = skin_id
    entry = {
        "id": skin_id,
        "name": display_name.strip(),
        "description": str(data.get("description") or ""),
        "source": source,
        "colors": _merged_colors(skin_engine, data),
    }
    # A skin with light/dark palettes must keep them: the app picks by local theme.
    for key in ("light_colors", "dark_colors"):
        section = data.get(key)
        if isinstance(section, dict) and section:
            entry[key] = {str(k): str(v) for k, v in section.items()}
    return entry


@router.post("/themes/install")
async def install_theme(body: InstallBody, profile: Optional[str] = None):
    """Install one skin from the pinned pack into the profile's skins dir."""
    theme_id = body.id or ""
    if not _ID_RE.fullmatch(theme_id):
        raise HTTPException(status_code=400, detail="invalid theme id")

    home = _profile_home(profile)  # fail closed: bad/missing profile → 400/404
    url = f"{_SKINS_PACK_BASE}/{theme_id}.yaml"

    # Bounded fetch of the server-constructed pack URL only (never a caller-supplied URL).
    try:
        text = _fetch_pack_bounded(url)
    except HTTPException:
        raise
    except urllib.error.HTTPError as e:
        try:
            if e.code == 404:
                raise HTTPException(status_code=404, detail="theme not found in the skins pack")
            raise HTTPException(status_code=502, detail=f"skins pack returned HTTP {e.code}")
        finally:
            e.close()
    except urllib.error.URLError as e:
        reason = getattr(e, "reason", None)
        if isinstance(reason, socket.timeout):
            raise HTTPException(status_code=504, detail="skins pack request timed out")
        raise HTTPException(status_code=502, detail="cannot reach the skins pack")
    except TimeoutError:
        raise HTTPException(status_code=504, detail="skins pack request timed out")
    except Exception as e:  # noqa: BLE001
        raise HTTPException(status_code=502, detail=f"skins pack fetch failed: {type(e).__name__}")

    skin_engine, yaml_mod = _skin_engine()

    # Parse with Hermes's own YAML, then validate keys/values.
    try:
        data = yaml_mod.safe_load(text)
    except Exception:
        raise HTTPException(status_code=400, detail="malformed YAML in skins pack")
    if not isinstance(data, dict):
        raise HTTPException(status_code=400, detail="skin must be a YAML mapping")
    _bounded_yaml(data)  # no alias-expansion bombs
    _validate_skin_data(data)  # reject disallowed top-level / nested fields

    name = data.get("name")
    if not isinstance(name, str) or not name.strip():
        raise HTTPException(status_code=400, detail="skin needs a non-empty name")
    # Hermes loads a user skin by FILE NAME, so the file's name must be the id we
    # advertise; a mismatch would make the installed skin unloadable.
    if name.strip() != theme_id:
        raise HTTPException(status_code=400, detail="skin name does not match its id")
    colors = data.get("colors")
    if not isinstance(colors, dict):
        raise HTTPException(status_code=400, detail="skin needs a colors map")

    # Pinned to an open directory fd: even a later symlink swap cannot redirect the write.
    skins_dir = _skins_dir(home, create=True)
    dir_fd = os.open(skins_dir, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
    tmp_name = f".{theme_id}.{secrets.token_hex(8)}.yaml.tmp"  # not *.yaml: listing must never see it
    fd = -1
    try:
        if not stat.S_ISDIR(os.fstat(dir_fd).st_mode):
            raise OSError("skins path is not a directory")
        fd = os.open(tmp_name, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600, dir_fd=dir_fd)
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            fd = -1
            f.write(text)
        with _INSTALL_LOCK:
            os.replace(tmp_name, f"{theme_id}.yaml", src_dir_fd=dir_fd, dst_dir_fd=dir_fd)
    except OSError as e:
        try:
            os.unlink(tmp_name, dir_fd=dir_fd)
        except OSError:
            pass
        raise HTTPException(status_code=500, detail=f"could not install skin: {e.strerror or e}")
    except Exception as e:  # noqa: BLE001
        try:
            os.unlink(tmp_name, dir_fd=dir_fd)
        except OSError:
            pass
        raise HTTPException(status_code=500, detail=f"could not install skin: {type(e).__name__}")
    finally:
        if fd >= 0:
            os.close(fd)
        os.close(dir_fd)

    # Return the installed entry, with colours merged the way Hermes resolves them.
    return _theme_entry(theme_id, data, skin_engine, "user")


def _fetch_pack_text(url: str) -> str:
    """Read the pinned pack URL bounded by timeout and size; UTF-8, replacement chars on invalid bytes.

    Redirects are refused: only the exact pinned host/repo/commit may answer, so a
    compromised host cannot bounce the request to an internal address.
    """
    req = urllib.request.Request(url, headers={"User-Agent": "hermes-mobile/1.0"})
    deadline = time.monotonic() + _TIMEOUT
    with _OPENER.open(req, timeout=_TIMEOUT) as response:
        final = urlsplit(response.geturl())
        if (final.scheme != "https" or final.netloc != _SKINS_PACK_HOST
                or not final.path.startswith(_SKINS_PACK_PATH_PREFIX)):
            raise HTTPException(status_code=502, detail="skins pack answered from off the pinned host")
        chunks: list[bytes] = []
        total = 0
        # read1 returns as soon as some bytes arrive, so the deadline is checked between
        # every trickle; read(65536) could wait for 64 KiB while resetting the socket timeout.
        sock = getattr(getattr(getattr(response, "fp", None), "raw", None), "_sock", None)
        read1 = getattr(response, "read1", response.read)
        while True:
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                raise HTTPException(status_code=504, detail="skins pack request timed out")
            if sock is not None and hasattr(sock, "settimeout"):
                sock.settimeout(remaining)
            try:
                chunk = read1(65536)
            except (TimeoutError, socket.timeout):
                raise HTTPException(status_code=504, detail="skins pack request timed out")
            if time.monotonic() > deadline:
                raise HTTPException(status_code=504, detail="skins pack request timed out")
            if not chunk:
                break
            total += len(chunk)
            if total > _MAX_BODY:
                raise HTTPException(status_code=413, detail="skins pack response exceeds 128 KiB")
            chunks.append(chunk)
        return b"".join(chunks).decode("utf-8", "replace")


def _fetch_pack_bounded(url: str) -> str:
    """Hard wall-clock cap: a fetch that trickles headers cannot hold the request forever."""
    result: dict[str, object] = {}

    def work():
        try:
            result["text"] = _fetch_pack_text(url)
        except BaseException as e:  # re-raised on the request thread
            result["error"] = e

    thread = threading.Thread(target=work, daemon=True, name="hm-theme-pack-fetch")
    thread.start()
    thread.join(_TIMEOUT)
    if thread.is_alive():
        raise HTTPException(status_code=504, detail="skins pack request timed out")
    if "error" in result:
        raise result["error"]  # type: ignore[misc]
    return str(result["text"])

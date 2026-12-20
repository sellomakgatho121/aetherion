#!/usr/bin/env python3
"""Focused tests for the theme catalog backend (dashboard/theme_api.py).

    python3 tools/test_theme_api.py

Hermes's skin engine is faked (so the real Hermes is never needed) and the jsDelivr
fetch is mocked, so no network is touched. The YAML reader is a small parser for the
subset the fixtures use (one level of nested string maps), so the test needs no
third-party YAML package.
"""
import importlib.util
import os
import sys
import tempfile
import types
import urllib.error
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
PLUGIN = HERE.parent / "hermes-plugin" / "hermes-mobile"
FAILS = 0


def check(name, cond, detail=""):
    global FAILS
    print(f"  [{'PASS' if cond else 'FAIL'}] {name}" + (f"  ({detail})" if detail and not cond else ""))
    FAILS += 0 if cond else 1


# ── a tiny YAML reader for the fixtures ─────────────────────────────────────

def mini_yaml(text):
    """Parse the fixture subset: `key: value` and one nested level of string maps."""
    root = {}
    section = None
    for raw in text.splitlines():
        if not raw.strip() or raw.lstrip().startswith("#"):
            continue
        if raw.startswith(" "):
            if section is None or ":" not in raw:
                raise ValueError(f"bad line: {raw!r}")
            key, value = raw.strip().split(":", 1)
            root[section][key.strip()] = _scalar(value.strip())
            continue
        if ":" not in raw:
            raise ValueError(f"bad line: {raw!r}")
        key, value = raw.split(":", 1)
        key = key.strip()
        value = value.strip()
        if value:
            root[key] = _scalar(value)
            section = None
        else:
            root[key] = {}
            section = key
    return root


def _scalar(value):
    if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
        return value[1:-1]
    if value.count("[") != value.count("]") or value.count("{") != value.count("}"):
        raise ValueError(f"unbalanced flow collection: {value!r}")
    if value in ("true", "false"):
        return value == "true"
    return value


# ── fake Hermes ─────────────────────────────────────────────────────────────

ROOT = Path(tempfile.mkdtemp(prefix="hm-theme-test-"))
HERMES_HOME = ROOT / ".hermes"
WORK_PROFILE = HERMES_HOME / "profiles" / "work"
(HERMES_HOME / "skins").mkdir(parents=True, exist_ok=True)
WORK_PROFILE.mkdir(parents=True, exist_ok=True)
(WORK_PROFILE / "skins").mkdir(parents=True, exist_ok=True)
(HERMES_HOME / "config.yaml").write_text("display:\n  skin: ares\n", encoding="utf-8")
(WORK_PROFILE / "config.yaml").write_text("display:\n  skin: slate\n", encoding="utf-8")

BUILTINS = {
    "default": {"name": "default", "description": "Classic", "colors": {"accent": "#FFD700", "text": "#FFF8DC"}},
    "ares": {"name": "ares", "description": "Crimson", "colors": {"accent": "#DD4A3A"}},
    "mono": {"name": "mono", "description": "Mono", "colors": {"accent": "#aaaaaa"}},
    "slate": {"name": "slate", "description": "Slate", "colors": {"accent": "#7eb8f6"}},
    "daylight": {"name": "daylight", "description": "Daylight", "colors": {"accent": "#2563EB"}},
    "warm-lightmode": {"name": "warm-lightmode", "description": "Warm", "colors": {"accent": "#8B4513"}},
    "poseidon": {"name": "poseidon", "description": "Poseidon", "colors": {"accent": "#5DB8F5"}},
    "sisyphus": {"name": "sisyphus", "description": "Sisyphus", "colors": {"accent": "#E7E7E7"}},
    "charizard": {"name": "charizard", "description": "Charizard", "colors": {"accent": "#F29C38"}},
}


def _build_skin_config(data):
    """Hermes's own merge: the default skin's colours under the skin's own."""
    merged = dict(BUILTINS["default"]["colors"])
    merged.update(data.get("colors") or {})
    return types.SimpleNamespace(colors=merged)


skin_mod = types.ModuleType("hermes_cli.skin_engine")
skin_mod._BUILTIN_SKINS = BUILTINS
skin_mod._build_skin_config = _build_skin_config
sys.modules["hermes_cli"] = types.ModuleType("hermes_cli")
sys.modules["hermes_cli.skin_engine"] = skin_mod

yaml_mod = types.ModuleType("hermes_yaml")
yaml_mod.safe_load = mini_yaml
sys.modules["hermes_yaml"] = yaml_mod

const_mod = types.ModuleType("hermes_constants")
const_mod.get_hermes_home = lambda: str(HERMES_HOME)
sys.modules["hermes_constants"] = const_mod

# ── the mocked pack ──────────────────────────────────────────────────────────

PACK_BODY = (
    "name: ocean\n"
    "description: Deep ocean blue\n"
    "colors:\n"
    "  ui_accent: \"#0066cc\"\n"
    "  background: \"#0a1a2a\"\n"
    "  ui_text: \"#FFF8DC\"\n"
    "branding:\n"
    "  prompt_symbol: \"~\"\n"
    "tool_prefix: \"|\"\n"
)


class _Response:
    PINNED = (
        "https://cdn.jsdelivr.net/gh/bchop-studio/hermes-skins-pack@"
        "e559b8d3082857a6e6788a8302812166629c2eef/skins/ocean.yaml"
    )

    def __init__(self, body, url=None):
        self._body = body
        self._url = url or self.PINNED
        self._done = False

    def geturl(self):
        return self._url

    def read(self, n=-1):
        if self._done:
            return b""
        self._done = True
        return self._body

    def __enter__(self):
        return self

    def __exit__(self, *a):
        return False


def fake_urlopen(req, timeout=None):
    url = req.full_url if hasattr(req, "full_url") else str(req)
    if url.endswith("/skins/ocean.yaml"):
        return _Response(PACK_BODY.encode())
    if url.endswith("/skins/mismatch.yaml"):
        return _Response(b"name: other\ndescription: x\ncolors:\n  ui_accent: \"#123456\"\n")
    if url.endswith("/skins/broken.yaml"):
        return _Response(b"name: broken\n  bad: [unclosed\n")
    if url.endswith("/skins/evil.yaml"):
        return _Response(b"name: evil\ndescription: x\ncolors:\n  ui_accent: \"#123456\"\ncustomCSS: body { display: none }\n")
    if url.endswith("/skins/badcolor.yaml"):
        return _Response(b"name: badcolor\ndescription: x\ncolors:\n  ui_accent: \"not-a-colour\"\n")
    if url.endswith("/skins/big.yaml"):
        return _Response(b"name: big\ndescription: x\ncolors:\n  ui_accent: \"#123456\"\n" + b"x" * (200 * 1024))
    if url.endswith("/skins/redirect.yaml"):
        return _Response(PACK_BODY.encode(), "http://127.0.0.1:80/internal")
    if url.endswith("/skins/missing.yaml"):
        raise urllib.error.HTTPError(url, 404, "Not Found", {}, None)
    raise urllib.error.URLError("no such pack url")


urllib.request.urlopen = fake_urlopen

# ── load the plugin ──────────────────────────────────────────────────────────

spec = importlib.util.spec_from_file_location("hm_plugin_api", PLUGIN / "dashboard" / "plugin_api.py")
api = importlib.util.module_from_spec(spec)
sys.modules["hm_plugin_api"] = api
spec.loader.exec_module(api)

# theme_api uses its own no-redirect opener: stub that one, not urllib.request.urlopen.
sys.modules["hm_theme_api"]._OPENER.open = lambda req, timeout=None: fake_urlopen(req, timeout)

try:
    from fastapi import FastAPI
    from fastapi.testclient import TestClient
except ImportError:
    print("  [SKIP] fastapi not installed (CI installs it)")
    sys.exit(0)

app = FastAPI()
app.include_router(api.router, prefix="/api/plugins/hermes-mobile")
client = TestClient(app)
P = "/api/plugins/hermes-mobile"


def skins_of(resp):
    return resp.json().get("skins", [])


def find(skins, ident):
    return next((s for s in skins if s.get("id") == ident), None)


# ── tests ────────────────────────────────────────────────────────────────────

print("GET /themes lists the built-ins")
r = client.get(f"{P}/themes")
check("list: 200", r.status_code == 200, r.text)
body = r.json()
ids = [s["id"] for s in skins_of(r)]
check("list: all 9 built-ins", set(ids) == set(BUILTINS), str(ids))
for s in skins_of(r):
    check(f"list: {s['id']} shape", set(s) == {"id", "name", "description", "source", "colors"}, str(s))
    check(f"list: {s['id']} source builtin", s["source"] == "builtin")
    check(f"list: {s['id']} colours merged", isinstance(s["colors"], dict) and len(s["colors"]) > 0)
    check(f"list: {s['id']} no branding/customCSS", "branding" not in s and "customCSS" not in s)

print("active skin is the profile's own")
check("list: default profile active", body.get("active") == "ares", f"got {body.get('active')}")
r = client.get(f"{P}/themes?profile=work")
check("list: work profile active", r.json().get("active") == "slate", f"got {r.json().get('active')}")
(HERMES_HOME / "config.yaml").unlink()
r = client.get(f"{P}/themes")
check("list: no config means default", r.json().get("active") == "default", f"got {r.json().get('active')}")
(HERMES_HOME / "config.yaml").write_text("display:\n  skin: ares\n", encoding="utf-8")

print("user skins are listed by file name")
(HERMES_HOME / "skins" / "mytheme.yaml").write_text(
    "name: Another Name\ndescription: mine\ncolors:\n  ui_accent: \"#112233\"\n", encoding="utf-8")
r = client.get(f"{P}/themes")
u = find(skins_of(r), "mytheme")
check("list: id is the file stem", u is not None, str([s["id"] for s in skins_of(r)]))
check("list: name is the YAML name", u and u["name"] == "Another Name", str(u))
check("list: user source", u and u["source"] == "user")
check("list: user colours merged", u and u["colors"].get("ui_accent") == "#112233", str(u))

print("a broken or unsafe user skin is skipped, not fatal")
(HERMES_HOME / "skins" / "unsafe.yaml").write_text(
    "name: unsafe\ncolors:\n  ui_accent: \"#112233\"\ncustomCSS: body { display: none }\n", encoding="utf-8")
(HERMES_HOME / "skins" / "garbage.yaml").write_text("name: [unclosed\n", encoding="utf-8")
r = client.get(f"{P}/themes")
check("list: still 200", r.status_code == 200, r.text)
ids = [s["id"] for s in skins_of(r)]
check("list: unsafe skin skipped", "unsafe" not in ids, str(ids))
check("list: garbage skin skipped", "garbage" not in ids, str(ids))
check("list: good skins still listed", "mytheme" in ids, str(ids))
(HERMES_HOME / "skins" / "unsafe.yaml").unlink()
(HERMES_HOME / "skins" / "garbage.yaml").unlink()

print("oversized and non-string-key skin files are skipped")
(HERMES_HOME / "skins" / "huge.yaml").write_text("name: huge\n" + "x" * (70 * 1024), encoding="utf-8")
(HERMES_HOME / "skins" / "badkey.yaml").write_text("name: badkey\ncolors:\n  ui_accent: \"#112233\"\n", encoding="utf-8")
raw = yaml_mod.safe_load
try:
    yaml_mod.safe_load = lambda text: {**raw(text), 7: "integer key"} if "badkey" in text else raw(text)
    r = client.get(f"{P}/themes")
finally:
    yaml_mod.safe_load = raw
ids = [s["id"] for s in skins_of(r)]
check("list: still 200 with huge/bad-key files", r.status_code == 200, r.text)
check("list: huge skin skipped", "huge" not in ids, str(ids))
check("list: non-string key skipped", "badkey" not in ids, str(ids))
check("list: good skins still listed", "mytheme" in ids, str(ids))
(HERMES_HOME / "skins" / "huge.yaml").unlink()
(HERMES_HOME / "skins" / "badkey.yaml").unlink()

print("POST /themes/install writes a normal Hermes skin")
r = client.post(f"{P}/themes/install", json={"id": "ocean"})
check("install: 200", r.status_code == 200, r.text)
entry = r.json()
check("install: entry shape", set(entry) == {"id", "name", "description", "source", "colors"}, str(entry))
check("install: id + source", entry["id"] == "ocean" and entry["source"] == "user")
check("install: entry name is the skin name", entry["name"] == "ocean", str(entry))
check("install: colours merged", entry["colors"].get("ui_accent") == "#0066cc", str(entry["colors"]))
written = HERMES_HOME / "skins" / "ocean.yaml"
check("install: file written", written.is_file())
check("install: file keeps the pack body", written.read_text(encoding="utf-8") == PACK_BODY)

print("install is per profile")
r = client.post(f"{P}/themes/install?profile=work", json={"id": "ocean"})
check("install profile: 200", r.status_code == 200, r.text)
check("install profile: file in the profile", (WORK_PROFILE / "skins" / "ocean.yaml").is_file())
check("install profile: default untouched by the profile write", written.is_file())

print("install rejects bad ids")
for bad in ("../evil", "Ocean", "", "a" * 65, "ocean/../x"):
    r = client.post(f"{P}/themes/install", json={"id": bad})
    check(f"reject id {bad!r}", r.status_code == 400, f"{r.status_code} {r.text}")

print("install rejects bad content")
r = client.post(f"{P}/themes/install", json={"id": "missing"})
check("missing in pack -> 404", r.status_code == 404, f"{r.status_code} {r.text}")
r = client.post(f"{P}/themes/install", json={"id": "broken"})
check("malformed YAML -> 400", r.status_code == 400, f"{r.status_code} {r.text}")
r = client.post(f"{P}/themes/install", json={"id": "mismatch"})
check("name/id mismatch -> 400", r.status_code == 400, f"{r.status_code} {r.text}")
check("mismatch: no file written", not (HERMES_HOME / "skins" / "mismatch.yaml").exists())
r = client.post(f"{P}/themes/install", json={"id": "badcolor"})
check("non-hex colour -> 400", r.status_code == 400, f"{r.status_code} {r.text}")
r = client.post(f"{P}/themes/install", json={"id": "evil"})
check("customCSS -> 400", r.status_code == 400, f"{r.status_code} {r.text}")
check("customCSS: no file written", not (HERMES_HOME / "skins" / "evil.yaml").exists())
r = client.post(f"{P}/themes/install", json={"id": "big"})
check("oversized -> 413", r.status_code == 413, f"{r.status_code} {r.text}")

print("YAML alias expansion is bounded")
tapi = sys.modules["hm_theme_api"]
from fastapi import HTTPException
deep = 1
for _ in range(10):
    deep = {"a": deep}
for label, value in [
    ("long string", {"colors": {"ui_accent": "x" * (128 * 1024 + 1)}}),
    ("many entries", {"colors": {f"k{i}": "#123456" for i in range(501)}}),
    ("deep nesting", deep),
]:
    try:
        tapi._bounded_yaml(value)
    except HTTPException as e:
        check(f"bounded: {label}", e.status_code == 400, str(e.detail))
    else:
        check(f"bounded: {label}", False, "accepted")
check("bounded: normal pack shape passes", tapi._bounded_yaml(mini_yaml(PACK_BODY)) > 0)

print("install refuses a pack redirect")
r = client.post(f"{P}/themes/install", json={"id": "redirect"})
check("redirect -> 502", r.status_code == 502, f"{r.status_code} {r.text}")
check("redirect: no file written", not (HERMES_HOME / "skins" / "redirect.yaml").exists())

print("a planted temp symlink cannot redirect the install")
victim = ROOT / "victim.txt"
victim.write_text("ORIGINAL", encoding="utf-8")
planted = HERMES_HOME / "skins" / ".ocean.yaml.tmp.999"
try:
    planted.symlink_to(victim)
except OSError:
    planted = None
r = client.post(f"{P}/themes/install", json={"id": "ocean"})
check("install with planted temp still works", r.status_code == 200, f"{r.status_code} {r.text}")
check("planted symlink target untouched", victim.read_text(encoding="utf-8") == "ORIGINAL")
if planted:
    planted.unlink()

print("install leaves no temporary files when the write fails")
(HERMES_HOME / "skins" / "ocean.yaml").unlink()
(HERMES_HOME / "skins" / "ocean.yaml").mkdir()  # a directory where the file goes: replace must fail
r = client.post(f"{P}/themes/install", json={"id": "ocean"})
check("install into a blocked path fails", r.status_code >= 400, f"{r.status_code} {r.text}")
leftovers = [p.name for p in (HERMES_HOME / "skins").iterdir() if p.name.startswith(".") and "tmp" in p.name]
check("install: no temp file left behind", not leftovers, str(leftovers))
(HERMES_HOME / "skins" / "ocean.yaml").rmdir()

print("unknown profiles fail closed")
r = client.get(f"{P}/themes?profile=nosuch")
check("list: unknown profile -> 404", r.status_code == 404, f"{r.status_code} {r.text}")
r = client.post(f"{P}/themes/install?profile=nosuch", json={"id": "ocean"})
check("install: unknown profile -> 404", r.status_code == 404, f"{r.status_code} {r.text}")
r = client.get(f"{P}/themes?profile=../evil")
check("list: bad profile -> 400", r.status_code == 400, f"{r.status_code} {r.text}")

print("nested non-string keys are refused")
tapi = sys.modules["hm_theme_api"]
for label, bad in [
    ("int colour key", {"name": "x", "colors": {1: "#123456"}}),
    ("bool branding key", {"name": "x", "branding": {True: "y"}}),
    ("null dark key", {"name": "x", "dark_colors": {None: "#123456"}}),
]:
    try:
        tapi._validate_skin_data(bad)
    except HTTPException as e:
        check(f"nested key: {label}", e.status_code == 400, str(e.detail))
    else:
        check(f"nested key: {label}", False, "accepted")

print("light/dark palettes survive listing")
entry = tapi._theme_entry("x", {
    "name": "x", "colors": {"ui_accent": "#111111"},
    "dark_colors": {"ui_accent": "#222222"}, "light_colors": {"ui_accent": "#eeeeee"}
}, skin_mod, "user")
check("entry: dark colours kept", entry.get("dark_colors", {}).get("ui_accent") == "#222222", str(entry))
check("entry: light colours kept", entry.get("light_colors", {}).get("ui_accent") == "#eeeeee", str(entry))

print("read timeouts answer 504")
class _TimeoutResponse(_Response):
    def read(self, n=-1):
        raise TimeoutError()

old_open = tapi._OPENER.open
tapi._OPENER.open = lambda req, timeout=None: _TimeoutResponse(b"")
r = client.post(f"{P}/themes/install", json={"id": "ocean"})
check("read timeout -> 504", r.status_code == 504, f"{r.status_code} {r.text}")
tapi._OPENER.open = old_open

print("special files and a symlinked skins dir fail closed")
fifo = HERMES_HOME / "skins" / "pipe.yaml"
os.mkfifo(fifo)
r = client.get(f"{P}/themes")
check("list: FIFO skipped, still 200", r.status_code == 200, r.text)
check("list: FIFO not listed", "pipe" not in [s["id"] for s in skins_of(r)])
fifo.unlink()

config = HERMES_HOME / "config.yaml"
config_backup = config.read_bytes()
config.unlink()
os.mkfifo(config)
r = client.get(f"{P}/themes")
check("list: FIFO config -> default active", r.status_code == 200 and r.json().get("active") == "default", r.text)
config.unlink()
config.write_bytes(config_backup)

profile = HERMES_HOME / "profiles" / "linky"
profile.mkdir(parents=True, exist_ok=True)
(profile / "config.yaml").write_text("display:\n  skin: default\n", encoding="utf-8")
outside = ROOT / "outside"
outside.mkdir(exist_ok=True)
(outside / "leak.yaml").write_text("name: leak\ncolors:\n  ui_accent: \"#112233\"\n", encoding="utf-8")
(profile / "skins").symlink_to(outside, target_is_directory=True)
check("symlinked skins: list refused", client.get(f"{P}/themes?profile=linky").status_code == 400)
check("symlinked skins: install refused", client.post(f"{P}/themes/install?profile=linky", json={"id": "ocean"}).status_code == 400)
check("symlinked skins: target untouched", not (outside / "ocean.yaml").exists())

print("dangling skins symlink fails closed with 400")
profile = HERMES_HOME / "profiles" / "dangling"
profile.mkdir(parents=True, exist_ok=True)
(profile / "config.yaml").write_text("display:\n  skin: default\n", encoding="utf-8")
(profile / "skins").symlink_to(ROOT / "missing-out", target_is_directory=True)
r = client.post(f"{P}/themes/install?profile=dangling", json={"id": "ocean"})
check("dangling symlink: 400 not 500", r.status_code == 400, f"{r.status_code} {r.text}")

print("FIFOs do not starve real skins")
fifos = []
for i in range(200):
    p = HERMES_HOME / "skins" / f"a{i:03d}.yaml"
    os.mkfifo(p)
    fifos.append(p)
(HERMES_HOME / "skins" / "z.yaml").write_text("name: z\ncolors:\n  ui_accent: \"#445566\"\n", encoding="utf-8")
r = client.get(f"{P}/themes")
check("FIFOs: list still 200", r.status_code == 200, r.text)
check("FIFOs: real skin still listed", "z" in [s["id"] for s in skins_of(r)])
for p in fifos:
    p.unlink()
(HERMES_HOME / "skins" / "z.yaml").unlink()

print("oversized config is bounded")
config = HERMES_HOME / "config.yaml"
config_backup = config.read_bytes()
config.write_text("display:\n  skin: ares\n" + "x" * (70 * 1024), encoding="utf-8")
r = client.get(f"{P}/themes")
check("oversized config -> default active", r.status_code == 200 and r.json().get("active") == "default", r.text)
config.write_text("display:\n  skin: ares\n" + "💩" * 40000, encoding="utf-8")  # many bytes, few characters
r = client.get(f"{P}/themes")
check("multibyte config -> default active", r.status_code == 200 and r.json().get("active") == "default", r.text)
config.write_bytes(config_backup)

print("a FIFO never blocks the bounded reader")
fifo = ROOT / "direct.fifo"
os.mkfifo(fifo)
try:
    tapi._read_regular(fifo, 100)
except ValueError:
    check("FIFO read refused immediately", True)
except Exception as e:
    check("FIFO read refused immediately", False, type(e).__name__)
else:
    check("FIFO read refused immediately", False, "accepted")
fifo.unlink()

print("a successful install leaves no temp skin")
temps = [p.name for p in (HERMES_HOME / "skins").iterdir() if "tmp" in p.name]
check("install: no temp skin file", not temps, str(temps))

print("open-phase timeout -> 504")
def _raise_timeout(req, timeout=None):
    raise TimeoutError()

old_open = tapi._OPENER.open
tapi._OPENER.open = _raise_timeout
r = client.post(f"{P}/themes/install", json={"id": "ocean"})
check("open timeout -> 504", r.status_code == 504, f"{r.status_code} {r.text}")
tapi._OPENER.open = old_open

print("the pack fetch has a hard wall-clock bound")
import time
old_fetch, old_timeout = tapi._fetch_pack_text, tapi._TIMEOUT
tapi._TIMEOUT = 0.2
tapi._fetch_pack_text = lambda url: (time.sleep(1), "too late")[1]
try:
    tapi._fetch_pack_bounded("https://example.invalid/x")
except HTTPException as e:
    check("slow fetch -> 504", e.status_code == 504, str(e.detail))
else:
    check("slow fetch -> 504", False, "returned")
finally:
    tapi._fetch_pack_text, tapi._TIMEOUT = old_fetch, old_timeout

print("FAILED" if FAILS else "all passed")
sys.exit(1 if FAILS else 0)

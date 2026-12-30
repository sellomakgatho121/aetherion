#!/usr/bin/env python3
"""Parity tests: the Blood port in tools/blood/changelog matches tools/changelog.py.

Builds the Blood binary from tools/blood with `blood build changelog -o ...` (or uses the binary named by
CHANGELOG_BLOOD_EXE), runs both implementations on the same fixture repositories and compares exit status, stdout,
stderr and every file left behind. Two differences are intentional and not compared as text: the usage message
(Python prints its docstring to stdout, Blood one line to stderr; both exit 2) and I/O error wording (Blood prints
"changelog: I/O error", Python a traceback; both exit 1).
"""
import contextlib
import importlib.util
import io
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
_spec = importlib.util.spec_from_file_location("changelog_py", HERE / "changelog.py")
cl = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cl)

CHANGELOG = """# What's new

Intro.

## Unreleased

- **Old entry.** Written before fragments.
  Second line.

## v0.8.66 (2026-10-29)

- **Shipped.** Already out.
"""


def build_blood():
    exe = os.environ.get("CHANGELOG_BLOOD_EXE")
    if exe:
        return Path(exe)
    blood = shutil.which("blood")
    if not blood:
        raise RuntimeError("blood is not on PATH; install Blood 0.0.28 or set CHANGELOG_BLOOD_EXE")
    out_dir = Path(tempfile.mkdtemp(prefix="changelog-blood-"))
    target = out_dir / ("changelog.exe" if os.name == "nt" else "changelog")
    proc = subprocess.run([blood, "build", "changelog", "-o", str(target)], cwd=HERE / "blood",
                          capture_output=True, text=True)
    if proc.returncode != 0 or not target.exists():
        shutil.rmtree(out_dir, ignore_errors=True)
        raise RuntimeError(f"blood build failed ({proc.returncode}):\n{proc.stdout}\n{proc.stderr}")
    return target


def run_py(argv, root):
    out, err = io.StringIO(), io.StringIO()
    code = 0
    with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
        try:
            code = cl.main(list(argv), root)
        except SystemExit as e:
            if e.code is None:
                code = 0
            elif isinstance(e.code, int):
                code = e.code
            else:
                print(e.code, file=sys.stderr)
                code = 1
        except Exception:
            code = 1  # an uncaught error exits 1 with a traceback on stderr; only the status is comparable
    return code, out.getvalue(), err.getvalue()


def run_blood(exe, argv, root, cwd):
    proc = subprocess.run([str(exe), "--root", str(root), *argv], cwd=cwd, capture_output=True)
    return proc.returncode, proc.stdout.decode("utf-8", "replace"), proc.stderr.decode("utf-8", "replace")


def normalize(data):
    return data.decode("utf-8", "replace").replace("\r\n", "\n").replace("\r", "\n")


def write_repo(root, changelog, frags, raw, dirs, crlf):
    root.mkdir(parents=True, exist_ok=True)
    if changelog is not None:
        data = changelog.replace("\n", "\r\n") if crlf else changelog
        (root / "CHANGELOG.md").write_bytes(data.encode("utf-8"))
    if frags is not None or raw is not None or dirs:
        changes = root / "changes"
        changes.mkdir(exist_ok=True)
        (changes / "README.md").write_bytes(b"# not a fragment\n")
        for name, text in (frags or {}).items():
            data = text.replace("\n", "\r\n") if crlf else text
            (changes / name).write_bytes(data.encode("utf-8"))
        for name, data in (raw or {}).items():
            (changes / name).write_bytes(data)
        for name in dirs:
            (changes / name).mkdir()


def snapshot(root):
    entries = {}
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames.sort()
        filenames.sort()
        rel = Path(dirpath).relative_to(root)
        for name in dirnames:
            entries[str(rel / name).replace("\\", "/") + "/"] = None
        for name in filenames:
            path = Path(dirpath) / name
            entries[str(path.relative_to(root)).replace("\\", "/")] = normalize(path.read_bytes())
    return entries


class Parity(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.exedir = None
        cls.exe = build_blood()
        if cls.exe.parent.name.startswith("changelog-blood-"):
            cls.exedir = cls.exe.parent

    @classmethod
    def tearDownClass(cls):
        if cls.exedir is not None:
            shutil.rmtree(cls.exedir, ignore_errors=True)

    def check(self, argv, *, changelog=CHANGELOG, frags=None, raw=None, dirs=(), crlf=False,
              usage=False, io_error=False):
        base = Path(tempfile.mkdtemp(prefix="changelog-parity-"))
        self.addCleanup(shutil.rmtree, base, True)
        py_root, bl_root = base / "py", base / "bl"
        for root in (py_root, bl_root):
            write_repo(root, changelog, frags, raw, dirs, crlf)
        pc, po, pe = run_py(argv, py_root)
        bc, bo, be = run_blood(self.exe, argv, bl_root, cwd=base)
        label = " ".join(argv) or "(no args)"
        self.assertEqual(pc, bc, f"{label}: exit status")
        if usage:
            self.assertEqual(bc, 2, f"{label}: usage exits 2")
            return
        self.assertEqual(po, bo, f"{label}: stdout")
        if not io_error:
            self.assertEqual(pe, be, f"{label}: stderr")
        else:
            self.assertEqual(bc, 1, f"{label}: I/O error exits 1")
            self.assertNotEqual(be, "", f"{label}: Blood reports the I/O error")
        self.assertEqual(snapshot(py_root), snapshot(bl_root), f"{label}: files after the run")

    def test_check(self):
        self.check(["check"])
        self.check(["check"], frags={"2026-10-30-good.md": "---\nrank: small\n---\n- **Good.** ok\n"})
        self.check(["check"], frags={
            "lock-screen.md": "- **A.** b\n",
            "2026-10-30-empty.md": "\n",
            "2026-10-30-prose.md": "Some text\n",
            "2026-10-30-heading.md": "- **A.** b\n## v1\n",
            "2026-10-30-rank.md": "---\nrank: huge\n---\n- **A.** b\n",
            "2026-10-30-key.md": "---\nsize: big\n---\n- **A.** b\n",
            "2026-10-30-open.md": "---\nrank: big\n- **A.** b\n",
            "2026-10-30-nobold.md": "- A plain bullet\n",
            "2026-10-30-long.md": "- **" + "x" * 81 + "** b\n",
            "2026-10-30-pr.md": "- **Fixed in #42.** b\n",
            "2026-10-30-emptyfile.md": "",
        }, dirs=("2026-10-30-dir.md",))
        self.check(["check"], frags={
            "2026-10-30-emptyfm.md": "---\n---\n- **Empty front matter.** ok\n",
            "2026-10-30-cr.md": "---\r\nrank: big\r\n---\r\n- **CRLF.** ok\r\n",
            "2026-10-30-tabs.md": "---\nrank: small\t\n---\n- **Tabs.** ok\n",
            "2026-10-30-quotes.md": "---\nrank: 'small'\n---\n- **Quotes.** ok\n",
            "2026-10-30-colon.md": "---\nrank: normal: extra\n---\n- **Colon.** ok\n",
        })
        self.check(["check"], frags={
            "2026-10-30-long.md": "- **" + "é" * 80 + "** ok\n",
            "2026-10-30-long2.md": "- **" + "é" * 81 + "** bad\n",
            "2026-10-30-emoji.md": "- **" + "😀" * 80 + "** ok\n",
        })
        self.check(["check"], crlf=True, frags={"2026-10-30-crlf.md": "- **CRLF.** x\n", "bad.md": "- **Bad.** y\n"})
        self.check(["check"], changelog=CHANGELOG, frags=None)

    def test_show(self):
        self.check([])
        self.check(["show"])
        self.check(["show"], frags={"2026-10-29-older.md": "- **Older.** x\n",
                                    "2026-10-30-newer.md": "- **Newer.** y\n  more\n"})
        self.check(["show"], frags={
            "2026-10-31-small.md": "---\nrank: small\n---\n- **Small fix.** s\n",
            "2026-10-30-big.md": "---\nrank: big\n---\n- **Big thing.** b\n",
            "2026-10-30-big2.md": "---\nrank: big\n---\n- **Big two.** c\n",
            "2026-10-31-plain.md": "- **Plain.** p\n",
            "2026-10-31-small2.md": "---\nrank: small\n---\n- **Small two.** t\n",
            "2026-10-31-empty.md": "\n",
        })
        self.check(["show"], changelog="# What's new\n\n## Unreleased\n\n",
                   frags={"2026-10-31-small.md": "---\nrank: small\n---\n- **Small fix.** s\n"})
        self.check(["show"], changelog="# What's new\n\n## Unreleased\n\n", frags={})
        self.check(["show"], frags=None)
        self.check(["show"], frags={
            "2026-10-30-rank.md": "---\nrank: huge\n---\n- **Rank.** r\n",
            "2026-10-30-open.md": "---\nrank: big\n- **Open.** o\n",
        })
        self.check(["show"], frags={"zzz.md": "- **Zzz.** z\n", "README.md": "# readme\n"})

    def test_page(self):
        self.check(["page", "v0.8.66"])
        self.check(["page", "v0.8.66"], changelog=(
            "# What's new\n\nIntro.\n\n## Unreleased\n\n- **Old entry.** Written before fragments.\n  Second line.\n\n"
            "## v0.8.66 (2026-10-29)\n\n- **Shipped.** Already\n  out.\n\n### Smaller changes and fixes\n\n"
            "- **Fix.** One\n  two.\n\n## v0.8.65 (2026-10-28)\n\n- **Old.** x\n"))
        self.check(["page", "v9.9.9"])
        self.check(["page", "v0.8.66"], changelog="# x\n\n## v0.8.66 (2026-10-29) some title\n\n- **A.** b\n\n## v0.8.65 (x)\n\n- c\n")
        self.check(["page", "v0.8.66"], changelog="# x\n\n## v0.8.66\n- **A.** b")
        self.check(["page", "v0.8.66.1"])
        self.check(["page", "v0.8.66"], crlf=True)
        self.check(["page", "v0.8.66"], changelog=(CHANGELOG + "\n## v0.8.65 (2026-10-28)\n\n- **Older.** Gone.\n"))

    def test_release(self):
        self.check(["release", "v0.8.70", "2026-11-01"], frags={"2026-10-30-newer.md": "- **Newer.** y\n"})
        self.check(["release", "v0.8.70"], frags={"2026-10-30-newer.md": "- **Newer.** y\n"})
        self.check(["release", "v0.8.70", "2026-11-01"], frags=None)
        self.check(["release", "v0.8.70", "2026-11-01"], crlf=True,
                   frags={"2026-10-30-newer.md": "- **Newer.** y\n"})
        self.check(["release", "v0.8.70", "2026-11-01"], frags={
            "2026-10-31-small.md": "---\nrank: small\n---\n- **Small fix.** s\n",
            "2026-10-30-big.md": "---\nrank: big\n---\n- **Big thing.** b\n",
        })

    def test_release_refusals(self):
        self.check(["release", "0.8.70", "2026-11-01"])
        self.check(["release", "v0.8.66", "2026-11-01"])
        self.check(["release", "v0.8.70", "2026-11-01"], changelog="# What's new\n\n## Unreleased\n\n", frags={})
        self.check(["release", "v0.8.70", "2026-11-01"],
                   changelog="# What's new\n\n## v1.0.0 (x)\n\n- a\n", frags={})
        self.check(["release", "v0.8.70", "2026-11-01"], frags={"bad.md": "- **A.** b\n"})
        self.check(["release", "v1.2.3\n", "2026-11-01"])

    def test_usage(self):
        for argv in (["bogus"], ["release"], ["release", "v0.8.70", "2026-11-01", "extra"],
                     ["page"], ["page", "v0.8.66", "x"], ["--root"]):
            with self.subTest(argv=argv):
                self.check(argv, usage=True)

    def test_io_errors(self):
        self.check(["show"], changelog=None, io_error=True)
        self.check(["release", "v0.8.70", "2026-11-01"], changelog=None, io_error=True)

    def test_real_repo(self):
        for argv in (["check"], ["show"]):
            with self.subTest(argv=argv):
                pc, po, pe = run_py(argv, REPO)
                bc, bo, be = run_blood(self.exe, argv, REPO, cwd=REPO)
                self.assertEqual(pc, bc, f"{argv}: exit status")
                self.assertEqual(po, bo, f"{argv}: stdout")
                self.assertEqual(pe, be, f"{argv}: stderr")


if __name__ == "__main__":
    unittest.main()

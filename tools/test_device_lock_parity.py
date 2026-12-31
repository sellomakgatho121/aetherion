#!/usr/bin/env python3
"""Parity tests: the Blood port in tools/blood/device_lock matches tools/device-lock.sh.

Builds the Blood binary with `blood build device_lock -o ...` (or uses DEVICE_LOCK_BLOOD_EXE) and runs both
implementations against a fresh lock folder seeded with the same lock directories. Each case compares exit status,
stdout, stderr, a marker file written by `run`'s command, and the resulting lock directories (owner file contents,
with `until` epochs compared to the same second-of-minute window since the two processes start at different times).
Fixed future/expired epochs are used for seeded locks so their output is deterministic. Documented differences not
compared verbatim: an empty SERIAL or WHO prints `device-lock: <NAME> must not be empty` in the port instead of
bash's `${1:?SERIAL}` error (both exit 1); an invalid octal MINUTES prints `device-lock: invalid octal MINUTES` instead of bash's
value-too-great-for-base error (both exit 1); an oversized MINUTES omits bash's integer-expected stderr line (both
exit 2 and print `MINUTES must be 1 to 240`); a command that cannot be started omits bash's "command not found"
line (both exit 127).
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
SCRIPT = REPO / "tools" / "device-lock.sh"

EPOCH_RE = re.compile(r"until=(\d+)")
TIME_RE = re.compile(r"until \d\d:\d\d")


def find_bash():
    env = os.environ.get("BASH")
    if env:
        return env
    if os.name == "nt":
        for candidate in (r"C:\Program Files\Git\bin\bash.exe", r"C:\Program Files\Git\usr\bin\bash.exe"):
            if Path(candidate).exists():
                return candidate
    return shutil.which("bash")


def build_blood(dest_dir: Path):
    exe = os.environ.get("DEVICE_LOCK_BLOOD_EXE")
    if exe:
        return Path(exe)
    blood = shutil.which("blood")
    if not blood:
        raise RuntimeError("blood is not on PATH; install Blood 0.0.28 or set DEVICE_LOCK_BLOOD_EXE")
    target = dest_dir / ("device_lock.exe" if os.name == "nt" else "device_lock")
    proc = subprocess.run([blood, "build", "device_lock", "-o", str(target)], cwd=HERE / "blood",
                          capture_output=True, text=True)
    if proc.returncode != 0 or not target.exists():
        raise RuntimeError(f"blood build failed ({proc.returncode}):\n{proc.stdout}\n{proc.stderr}")
    return target


def norm(data):
    return data.decode("utf-8", "replace").replace("\r\n", "\n").replace("\r", "\n")


def snapshot(locks: Path):
    """Read back the lock directory tree: owner contents (LF-normalized) and plain files."""
    out = {}
    if not locks.exists():
        return out
    for entry in sorted(os.listdir(locks)):
        path = locks / entry
        if path.is_dir():
            owner = path / "owner"
            out[entry] = norm(owner.read_bytes()) if owner.exists() else None
        else:
            out[entry] = "<file>:" + norm(path.read_bytes())
    return out


class DeviceLockParity(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.bash = find_bash()
        if not cls.bash or not Path(cls.bash).exists():
            raise unittest.SkipTest("no bash found (set BASH)")
        cls.root = Path(tempfile.mkdtemp(prefix="device-lock-parity-"))
        cls.exe = build_blood(cls.root)
        cls.base_env = os.environ.copy()
        for k in list(cls.base_env):
            if k.upper().startswith("HM_DEVICE_LOCKS"):
                del cls.base_env[k]

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(getattr(cls, "root", ""), ignore_errors=True)

    def run_one(self, impl, args, spec, extra_env):
        case = Path(tempfile.mkdtemp(prefix="case-", dir=str(self.root))) / impl
        locks = case / "locks"
        locks.mkdir(parents=True)
        marker = case / "marker"
        for name, owner in spec.items():
            path = locks / name
            if owner == "<file>":
                path.write_text("not a directory\n", encoding="utf-8", newline="\n")
            else:
                path.mkdir()
                if owner is not None:
                    with open(path / "owner", "w", encoding="utf-8", newline="\n") as fh:
                        fh.write(owner)
        env = self.base_env.copy()
        env["HM_DEVICE_LOCKS"] = str(locks)
        env["HM_LOCK_MARKER"] = str(marker)
        env.update(extra_env)
        if impl == "sh":
            cmd = [self.bash, str(SCRIPT), *args]
        else:
            cmd = [str(self.exe), *args]
        proc = subprocess.run(cmd, cwd=str(case), env=env, capture_output=True, timeout=60)
        return {
            "rc": proc.returncode,
            "stdout": norm(proc.stdout),
            "stderr": norm(proc.stderr),
            "files": snapshot(locks),
            "marker": marker.exists(),
        }

    def check(self, name, args, spec=None, env=None, exact_stderr=True, epoch_tolerance=3, expected_minutes=None):
        spec = dict(spec or {})
        env = dict(env or {})
        # Run both implementations back-to-back so wall-clock epochs differ by at most a second.
        t0 = int(time.time())
        sh = self.run_one("sh", args, spec, env)
        blood = self.run_one("blood", args, spec, env)
        clock = int(time.time()) - t0
        self.assertEqual(sh["rc"], blood["rc"], f"{name}: returncode")
        self.assertEqual(sh["marker"], blood["marker"], f"{name}: marker")
        if exact_stderr:
            self.assertEqual(sh["stderr"], blood["stderr"], f"{name}: stderr")
        if sh["stdout"] == blood["stdout"]:
            pass
        elif TIME_RE.search(sh["stdout"]) and TIME_RE.search(blood["stdout"]):
            # The two processes can straddle a minute boundary when printing HH:MM of a fresh lock.
            self.assertEqual(TIME_RE.sub("until HH:MM", sh["stdout"]),
                             TIME_RE.sub("until HH:MM", blood["stdout"]), f"{name}: stdout")
            sh_hh, sh_mm = map(int, TIME_RE.search(sh["stdout"]).group(0).split()[-1].split(":"))
            bl_hh, bl_mm = map(int, TIME_RE.search(blood["stdout"]).group(0).split()[-1].split(":"))
            diff = abs((bl_hh * 60 + bl_mm) - (sh_hh * 60 + sh_mm))
            self.assertLessEqual(diff, 1, f"{name}: stdout times differ by more than a minute")
        else:
            self.assertEqual(sh["stdout"], blood["stdout"], f"{name}: stdout")
        self.assertEqual(set(sh["files"]), set(blood["files"]), f"{name}: lock entries")
        for entry in sh["files"]:
            a, b = sh["files"][entry], blood["files"][entry]
            if a is None or b is None or not a or not b or "until=" not in a or "until=" not in b:
                self.assertEqual(a, b, f"{name}: {entry} differs")
                continue
            ma, mb = EPOCH_RE.search(a), EPOCH_RE.search(b)
            self.assertTrue(ma and mb, f"{name}: {entry} owner differs\nsh: {a!r}\nblood: {b!r}")
            self.assertEqual(a[:ma.start()], b[:mb.start()], f"{name}: {entry} owner prefix differs")
            self.assertLessEqual(abs(int(ma.group(1)) - int(mb.group(1))), epoch_tolerance + clock,
                                 f"{name}: {entry} until epochs differ: {a!r} vs {b!r}")
            if expected_minutes is not None:
                want = t0 + expected_minutes * 60
                for label, text, m in (("sh", a, ma), ("blood", b, mb)):
                    self.assertLessEqual(abs(int(m.group(1)) - want), 4 + clock,
                                         f"{name}: {label} {entry} until is not ~{expected_minutes} min away: {text!r}")
        return sh, blood

    def test_status(self):
        future = f"who=A\nuntil={int(time.time()) + 3600}\n"
        expired = f"who=A\nuntil={int(time.time()) - 60}\n"
        self.check("status empty", ["status"], {})
        self.check("status fixed future lock", ["status"], {"phone": future})
        self.check("status fixed expired lock", ["status"], {"phone": expired})
        self.check("status sorted, skips hidden, files and expired", ["status"], {
            "b-phone": f"who=B\nuntil={int(time.time()) + 3600}\n",
            "a-phone": f"who=A\nuntil={int(time.time()) + 3600}\n",
            "192.168.1.5_5555": f"who=C\nuntil={int(time.time()) + 3600}\n",
            "gone": expired,
            ".hidden": None,
            "plain": "<file>",
        })
        self.check("status directory without owner", ["status"], {"phone": None})
        self.check("status with extra arguments", ["status", "ignored"], {})

    def test_hold(self):
        future = f"who=A\nuntil={int(time.time()) + 3600}\n"
        expired = f"who=A\nuntil={int(time.time()) - 60}\n"
        self.check("hold new lock", ["hold", "emulator-5554", "A"], {}, expected_minutes=30)
        self.check("hold with colon serial", ["hold", "192.168.1.5:5555", "A", "5"], {}, expected_minutes=5)
        self.check("hold busy", ["hold", "phone", "B"], {"phone": future})
        self.check("hold extends own lock", ["hold", "phone", "A", "60"], {"phone": future}, expected_minutes=60)
        sh, blood = self.check("hold takes expired lock", ["hold", "phone", "B"], {"phone": expired}, expected_minutes=30)
        self.assertEqual(sh["stdout"], blood["stdout"])
        self.check("hold takes directory without owner", ["hold", "phone", "B"], {"phone": None}, expected_minutes=30)
        self.check("hold takes over plain file", ["hold", "phone", "B"], {"phone": "<file>"}, expected_minutes=30)
        self.check("hold extra arguments are ignored", ["hold", "phone", "A", "10", "extra"], {}, expected_minutes=10)
        self.check("hold empty MINUTES uses default", ["hold", "phone", "A", ""], {}, expected_minutes=30)
        self.check("hold leading-zero MINUTES are octal", ["hold", "phone", "A", "0240"], {}, expected_minutes=160)
        self.check("hold MINUTES 010", ["hold", "phone", "A", "010"], {}, expected_minutes=8)
        self.check("hold MINUTES 08 (invalid octal)", ["hold", "phone", "A", "08"], {}, exact_stderr=False)
        self.check("hold MINUTES not a number", ["hold", "phone", "A", "abc"], {})
        self.check("hold MINUTES zero", ["hold", "phone", "A", "0"], {})
        self.check("hold MINUTES above 240", ["hold", "phone", "A", "241"], {})
        self.check("hold oversized MINUTES", ["hold", "phone", "A", "99999999999999999999"], {}, exact_stderr=False)

    def test_release(self):
        future = f"who=A\nuntil={int(time.time()) + 3600}\n"
        expired = f"who=A\nuntil={int(time.time()) - 60}\n"
        self.check("release not locked", ["release", "phone", "A"], {})
        self.check("release by a different holder", ["release", "phone", "B"], {"phone": future})
        self.check("release by the holder", ["release", "phone", "A"], {"phone": future})
        self.check("release an expired lock held by someone else", ["release", "phone", "B"], {"phone": expired})
        self.check("release with colon serial", ["release", "192.168.1.5:5555", "A"],
                   {"192.168.1.5_5555": "who=A\nuntil=" + str(int(time.time()) + 3600) + "\n"})

    def test_run(self):
        py = sys.executable
        ok = [py, "-c", "import os; open(os.environ['HM_LOCK_MARKER'], 'w').write('ran')"]
        fail = [py, "-c", "import os, sys; open(os.environ['HM_LOCK_MARKER'], 'w').write('ran'); sys.exit(3)"]
        future = f"who=A\nuntil={int(time.time()) + 3600}\n"
        self.check("run holds, runs and releases", ["run", "phone", "A", *ok], {}, expected_minutes=30)
        self.check("run passes on a failure and still releases", ["run", "phone", "A", *fail], {}, expected_minutes=30)
        self.check("run with colon serial", ["run", "192.168.1.5:5555", "A", *ok], {}, expected_minutes=30)
        self.check("run refuses when busy", ["run", "phone", "B", *ok], {"phone": future})
        self.check("run missing command", ["run", "phone", "A", "no-such-cmd-xyz"], {}, exact_stderr=False)

    def test_usage_and_identity(self):
        for name, args in [
            ("no arguments", []),
            ("unknown command", ["nonsense"]),
            ("hold without WHO", ["hold", "phone"]),
            ("release with one argument", ["release", "phone"]),
            ("release with three arguments", ["release", "phone", "A", "extra"]),
            ("run without CMD", ["run", "phone", "A"]),
        ]:
            self.check(name, args, {})
        for name, args, missing in [
            ("hold with empty SERIAL", ["hold", "", "A"], "SERIAL"),
            ("hold with empty WHO", ["hold", "phone", ""], "WHO"),
            ("release with empty SERIAL", ["release", "", "A"], "SERIAL"),
            ("release with empty WHO", ["release", "phone", ""], "WHO"),
        ]:
            sh, blood = self.check(name, args, {}, exact_stderr=False)
            self.assertEqual(sh["rc"], 1)
            self.assertIn(missing, sh["stderr"])
            self.assertIn(missing, blood["stderr"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
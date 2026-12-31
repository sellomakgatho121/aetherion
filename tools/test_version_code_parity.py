#!/usr/bin/env python3
"""Parity tests: the Blood port in tools/blood/version_code matches tools/version-code.sh.

Builds the Blood binary with `blood build version_code -o ...` (or uses VERSION_CODE_BLOOD_EXE), runs both
implementations on the same inputs and compares exit status, stdout and stderr. The only intentional difference is
no argument at all: the bash script's `set -u` makes it exit 1 with an "unbound variable" shell error, the Blood
port prints the invalid-format message and exits 1. Both refuse.
"""
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent


def find_bash():
    env = os.environ.get("BASH")
    if env:
        return env
    if os.name == "nt":
        for candidate in (r"C:\Program Files\Git\bin\bash.exe", r"C:\Program Files\Git\usr\bin\bash.exe"):
            if Path(candidate).exists():
                return candidate
    found = shutil.which("bash")
    return found


def build_blood():
    exe = os.environ.get("VERSION_CODE_BLOOD_EXE")
    if exe:
        return Path(exe)
    blood = shutil.which("blood")
    if not blood:
        raise RuntimeError("blood is not on PATH; install Blood 0.0.28 or set VERSION_CODE_BLOOD_EXE")
    out_dir = Path(tempfile.mkdtemp(prefix="version-code-blood-"))
    target = out_dir / ("version_code.exe" if os.name == "nt" else "version_code")
    proc = subprocess.run([blood, "build", "version_code", "-o", str(target)], cwd=HERE / "blood",
                          capture_output=True, text=True)
    if proc.returncode != 0 or not target.exists():
        shutil.rmtree(out_dir, ignore_errors=True)
        raise RuntimeError(f"blood build failed ({proc.returncode}):\n{proc.stdout}\n{proc.stderr}")
    return target


def norm(data):
    return data.decode("utf-8", "replace").replace("\r\n", "\n").replace("\r", "\n")


class VersionCodeParity(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.bash = find_bash()
        if not cls.bash or not Path(cls.bash).exists():
            raise unittest.SkipTest("no bash found (set BASH)")
        cls.exe = build_blood()

    def run_script(self, argv):
        proc = subprocess.run([self.bash, "tools/version-code.sh", *argv], cwd=REPO, capture_output=True)
        return proc.returncode, norm(proc.stdout), norm(proc.stderr)

    def run_blood(self, argv):
        proc = subprocess.run([str(self.exe), *argv], cwd=REPO, capture_output=True)
        return proc.returncode, norm(proc.stdout), norm(proc.stderr)

    def test_cases(self):
        cases = [
            ["0.9.9"], ["v0.9.9"], ["0.10.0"], ["0.9.999"], ["1.0"], ["1.2.3"], ["0.09.010"],
            ["2099.999.999"], ["0.0.5"], ["0.0.908"], ["0.0.909"], ["0.9.1000"], ["0.1000.0"],
            ["2100.0.0"], [""], ["abc"], ["1.2.3.4"], ["1.2.x"], ["-1.2.3"], ["1.2.3 "],
            ["vv1.2.3"], ["02099.999.999"], ["--help"], ["v1.2"], ["0.999.999"], ["0.9.9", "extra"],
            ["v2100.0.0"], ["0.9."], ["0..9"], ["00.00.909"],
        ]
        for argv in cases:
            with self.subTest(argv=argv):
                self.assertEqual(self.run_blood(argv), self.run_script(argv))

    def test_no_argument_both_refuse(self):
        b = self.run_blood([])
        s = self.run_script([])
        self.assertEqual(b[0], 1)
        self.assertEqual(s[0], 1)
        self.assertEqual(b[1], "")
        self.assertIn("not a.b.c", b[2])


if __name__ == "__main__":
    unittest.main()
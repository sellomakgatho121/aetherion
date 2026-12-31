#!/usr/bin/env python3
"""Parity tests: the Blood port in tools/blood/ci_changes matches tools/ci-changes.sh.

Builds the Blood binary with `blood build ci_changes -o ...` (or uses CI_CHANGES_BLOOD_EXE), feeds both the same
stdin bytes and compares exit status, stdout and stderr.
"""
import os
import shutil
import subprocess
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
    return shutil.which("bash")


def build_blood():
    exe = os.environ.get("CI_CHANGES_BLOOD_EXE")
    if exe:
        return Path(exe)
    blood = shutil.which("blood")
    if not blood:
        raise RuntimeError("blood is not on PATH; install Blood 0.0.28 or set CI_CHANGES_BLOOD_EXE")
    out_dir = Path(tempfile.mkdtemp(prefix="ci-changes-blood-"))
    target = out_dir / ("ci_changes.exe" if os.name == "nt" else "ci_changes")
    proc = subprocess.run([blood, "build", "ci_changes", "-o", str(target)], cwd=HERE / "blood",
                          capture_output=True, text=True)
    if proc.returncode != 0 or not target.exists():
        shutil.rmtree(out_dir, ignore_errors=True)
        raise RuntimeError(f"blood build failed ({proc.returncode}):\n{proc.stdout}\n{proc.stderr}")
    return target


def norm(data):
    return data.decode("utf-8", "replace").replace("\r\n", "\n").replace("\r", "\n")


class CiChangesParity(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.bash = find_bash()
        if not cls.bash or not Path(cls.bash).exists():
            raise unittest.SkipTest("no bash found (set BASH)")
        cls.exe = build_blood()

    def run_script(self, data):
        proc = subprocess.run([self.bash, "tools/ci-changes.sh"], cwd=REPO, input=data, capture_output=True)
        return proc.returncode, norm(proc.stdout), norm(proc.stderr)

    def run_blood(self, data):
        proc = subprocess.run([str(self.exe)], cwd=REPO, input=data, capture_output=True)
        return proc.returncode, norm(proc.stdout), norm(proc.stderr)

    CASES = [
        b"all\n",
        b"",
        b"web/src/gateway.ts",
        b"web/src/gateway.ts\n",
        b"\n",
        b"docs/spec/03-04-composer.md\nREADME.md\nchanges/2026-11-01-x.md\n",
        b"hermes-plugin/hermes-mobile/__init__.py\ntools/test_canvas.py\n",
        b"android/src/com/omarqaterge/hermesmobile/MainActivity.java\n",
        b"web/src/gateway.ts\n",
        b"tools/web-e2e/checks/03-streaming-and-goal.cjs\n",
        b"tools/web-e2e/mock.cjs\n",
        b"tools/web-e2e/run.sh\n",
        b"tools/web-e2e/fixtures/hermes-providers.json\n",
        b"tools/hermes-contract/contract.cjs\n",
        b"web/vendor/hermes-shared/.hermes-commit\n",
        b"hermes/patches/0001-x.patch\n",
        b".github/workflows/ci.yml\n",
        b"phone/bootstrap.sh\n",
        b"tools/device-lock.sh\n",
        b"tools/pack_image.py\n",
        b"tools/other.py\n",
        b"tools/sub/x.sh\n",
        b"tools/x.ps1\n",
        b"tools/local_fake_server.py\n",
        b"tools/local_auth_cases.py\n",
        b"tools/local-auth-vectors.json\n",
        b"hermes-plugin/hermes-mobile/local_auth.py\n",
        b"hermes-plugin/hermes-mobile/dashboard/plugin_api.py\n",
        b"hermes-plugin/hermes-mobile/cron_ticker.py\n",
        b"hermes-plugin/hermes-mobile/canvas.py\n",
        b"android/build.sh\n",
        b"android/src/com/omarqaterge/hermesmobile/LocalAuth.java\n",
        b"android/src/com/omarqaterge/hermesmobile/LocalClient.java\n",
        b"android/src/com/omarqaterge/hermesmobile/LocalServer.java\n",
        b"tools/ci-changes.sh\n",
        b"all\r\nweb/src/x.ts\r\n",
        b"web/a.ts\nweb/b.ts",
        b"\n\n",
    ]

    def test_cases(self):
        for data in self.CASES:
            with self.subTest(input=data):
                self.assertEqual(self.run_blood(data), self.run_script(data))


if __name__ == "__main__":
    unittest.main()
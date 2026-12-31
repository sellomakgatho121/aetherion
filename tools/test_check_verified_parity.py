#!/usr/bin/env python3
"""Parity tests: the Blood port in tools/blood/check_verified matches tools/check-verified.sh.

Builds the Blood binary with `blood build check_verified -o ...` (or uses CHECK_VERIFIED_BLOOD_EXE), builds a temp git
repository with stamped, unstamped, empty-stamp, indented, inline, tab and merged commits, and compares exit status,
stdout and stderr for report and --enforce runs over several ranges.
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
    exe = os.environ.get("CHECK_VERIFIED_BLOOD_EXE")
    if exe:
        return Path(exe)
    blood = shutil.which("blood")
    if not blood:
        raise RuntimeError("blood is not on PATH; install Blood 0.0.28 or set CHECK_VERIFIED_BLOOD_EXE")
    out_dir = Path(tempfile.mkdtemp(prefix="check-verified-blood-"))
    target = out_dir / ("check_verified.exe" if os.name == "nt" else "check_verified")
    proc = subprocess.run([blood, "build", "check_verified", "-o", str(target)], cwd=HERE / "blood",
                          capture_output=True, text=True)
    if proc.returncode != 0 or not target.exists():
        shutil.rmtree(out_dir, ignore_errors=True)
        raise RuntimeError(f"blood build failed ({proc.returncode}):\n{proc.stdout}\n{proc.stderr}")
    return target


def norm(data):
    return data.decode("utf-8", "replace").replace("\r\n", "\n").replace("\r", "\n")


def git(repo, *args):
    proc = subprocess.run(
        ["git", "-C", str(repo), "-c", "user.name=t", "-c", "user.email=t@example.invalid",
         "-c", "commit.gpgsign=false", *args],
        capture_output=True, text=True,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"git {' '.join(args)} failed: {proc.stdout}\n{proc.stderr}")
    return proc.stdout.strip()


def commit(repo, subject, *body):
    args = ["commit", "--allow-empty", "-m", subject]
    for part in body:
        args += ["-m", part]
    git(repo, *args)
    return git(repo, "rev-parse", "HEAD")


class CheckVerifiedParity(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.bash = find_bash()
        if not cls.bash or not Path(cls.bash).exists():
            raise unittest.SkipTest("no bash found (set BASH)")
        cls.exe = build_blood()
        cls.repo = Path(tempfile.mkdtemp(prefix="check-verified-repo-"))
        git(cls.repo, "init", "-b", "main")
        cls.base = commit(cls.repo, "base")
        cls.shas = []
        cls.shas.append(commit(cls.repo, "With a line", "Body.", "Verified: tools/check.sh web; no phone"))
        cls.shas.append(commit(cls.repo, "Lower case", "verified: none (docs only)"))
        cls.shas.append(commit(cls.repo, "Empty stamp", "Verified:"))
        cls.shas.append(commit(cls.repo, "Space stamp", "Verified:   "))
        cls.shas.append(commit(cls.repo, "Tab after colon", "Verified:\tok"))
        cls.shas.append(commit(cls.repo, "Indented", "  Verified: indented"))
        cls.shas.append(commit(cls.repo, "Inline mention", "Body mentions it was verified: but not on its own line."))
        cls.shas.append(commit(cls.repo, "Later line", "Line one\nVerified: on second line"))
        cls.shas.append(commit(cls.repo, "Colon then text no space", "Verified:nospace"))
        cls.shas.append(commit(cls.repo, "No stamp at all", "Body."))
        git(cls.repo, "checkout", "-b", "side")
        cls.side = commit(cls.repo, "Side work", "Verified: by hand")
        cls.side_missing = commit(cls.repo, "Side without stamp", "Body.")
        git(cls.repo, "checkout", "main")
        git(cls.repo, "merge", "--no-ff", "side", "-m", "Merge side")
        cls.merge = git(cls.repo, "rev-parse", "HEAD")
        # A branch with an unstamped commit on the side to see it listed too.
        cls.cases = [
            [],
            ["--enforce"],
            [f"{cls.base}..main"],
            ["--enforce", f"{cls.base}..main"],
            [f"{cls.base}..{cls.shas[0]}"],
            [f"{cls.base}..{cls.shas[1]}"],
            ["--enforce", f"{cls.base}..{cls.shas[1]}"],
            [f"{cls.shas[1]}..{cls.shas[3]}"],
            [f"{cls.shas[3]}..{cls.shas[4]}"],
            [f"{cls.shas[0]}..{cls.shas[9]}"],
            ["--enforce", f"{cls.shas[0]}..{cls.shas[9]}"],
            ["main..main"],
            ["--enforce", "main..main"],
            ["not-a-range..HEAD"],
            ["--enforce"],
            [f"{cls.side_missing}..main"],
            [f"{cls.side}..main"],
        ]

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(getattr(cls, "repo", ""), ignore_errors=True)
        try:
            shutil.rmtree(Path(cls.exe).parent, ignore_errors=True)
        except Exception:
            pass

    def run_script(self, args):
        env = dict(os.environ)
        env["HM_REPO_DIR"] = self.repo.as_posix()
        proc = subprocess.run([self.bash, "tools/check-verified.sh", *args], cwd=REPO, env=env,
                              capture_output=True)
        return proc.returncode, norm(proc.stdout), norm(proc.stderr)

    def run_blood(self, args):
        env = dict(os.environ)
        env.pop("HM_REPO_DIR", None)
        proc = subprocess.run([str(self.exe), *args], cwd=self.repo, env=env, capture_output=True)
        return proc.returncode, norm(proc.stdout), norm(proc.stderr)

    def test_ranges(self):
        for args in self.cases:
            with self.subTest(args=args):
                self.assertEqual(self.run_blood(args), self.run_script(args))


if __name__ == "__main__":
    unittest.main()

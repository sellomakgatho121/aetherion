#!/usr/bin/env python3
"""Parity tests: the Blood port in tools/blood/hermes_patches matches phone/hermes-patches.sh.

Builds the Blood binary with `blood build hermes_patches -o ...` (or uses HERMES_PATCHES_BLOOD_EXE), builds a temp
git repository with a fake Hermes checkout (an upstream commit, an applied working-tree change, and pending,
malformed-From and conflicting patches under hermes/patches), then runs status, apply, revert and an unknown
command on fresh copies of the repo with each implementation and compares exit status, stdout, stderr and the
working tree. The script is run from a phone/ folder copy so its default patch dir is the temp repo's hermes/patches,
like the port's default under the current directory.
Documented differences not compared here: a missing patch dir or checkout prints one error line in the port instead
of bash's cd error (both exit 1), and an empty patch dir is an empty list in the port where bash keeps the literal
glob and reports `conflict *.patch` (with sed's read error).
"""
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
SCRIPT = REPO / "phone" / "hermes-patches.sh"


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
    exe = os.environ.get("HERMES_PATCHES_BLOOD_EXE")
    if exe:
        return Path(exe)
    blood = shutil.which("blood")
    if not blood:
        raise RuntimeError("blood is not on PATH; install Blood 0.0.28 or set HERMES_PATCHES_BLOOD_EXE")
    out_dir = Path(tempfile.mkdtemp(prefix="hermes-patches-blood-"))
    target = out_dir / ("hermes_patches.exe" if os.name == "nt" else "hermes_patches")
    proc = subprocess.run([blood, "build", "hermes_patches", "-o", str(target)], cwd=HERE / "blood",
                          capture_output=True, text=True)
    if proc.returncode != 0 or not target.exists():
        shutil.rmtree(out_dir, ignore_errors=True)
        raise RuntimeError(f"blood build failed ({proc.returncode}):\n{proc.stdout}\n{proc.stderr}")
    return target


def norm(data):
    return data.decode("utf-8", "replace").replace("\r\n", "\n").replace("\r", "\n")


def git(repo, *args, text=True):
    proc = subprocess.run(
        ["git", "-C", str(repo), "-c", "core.autocrlf=false", "-c", "user.name=t",
         "-c", "user.email=t@example.invalid", "-c", "commit.gpgsign=false", *args],
        capture_output=True, text=text,
    )
    if proc.returncode != 0:
        out = proc.stdout if text else proc.stdout.decode("utf-8", "replace")
        err = proc.stderr if text else proc.stderr.decode("utf-8", "replace")
        raise RuntimeError(f"git {' '.join(args)} failed ({proc.returncode}): {out}\n{err}")
    return proc.stdout


def write(path, text):
    path.write_bytes(text.encode("utf-8"))


class HermesPatchesParity(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.bash = find_bash()
        if not cls.bash or not Path(cls.bash).exists():
            raise unittest.SkipTest("no bash found (set BASH)")
        cls.exe = build_blood()
        cls.template = Path(tempfile.mkdtemp(prefix="hermes-patches-template-")) / "repo"
        repo = cls.template
        agent = repo / "agent"
        patches = repo / "hermes" / "patches"
        ok_patches = repo / "hermes" / "patches-ok"
        (repo / "phone").mkdir(parents=True)
        patches.mkdir(parents=True)
        ok_patches.mkdir(parents=True)
        shutil.copyfile(SCRIPT, repo / "phone" / "hermes-patches.sh")

        agent.mkdir()
        git(agent, "init", "-b", "main")
        git(agent, "config", "core.autocrlf", "false")
        write(agent / "hello.py", "line one\nline two\nline three\n")
        write(agent / "other.txt", "alpha\nbeta\n")
        write(agent / "applied.txt", "base\n")
        write(agent / "extra.txt", "extra\n")
        git(agent, "add", "-A")
        git(agent, "commit", "-m", "base")

        write(agent / "upstream.txt", "upstream\n")
        git(agent, "add", "upstream.txt")
        git(agent, "commit", "-m", "upstream change")
        write(patches / "0001-upstream.patch", git(agent, "format-patch", "-1", "--stdout", "HEAD"))

        write(agent / "applied.txt", "base\napplied change\n")
        write(patches / "0002-applied.patch", git(agent, "diff", "--no-color"))

        write(agent / "hello.py", "line one\nline two changed\nline three\n")
        write(patches / "0003-pending.patch", git(agent, "diff", "--no-color", "--", "hello.py"))
        write(agent / "hello.py", "line one\nline two\nline three\n")

        write(agent / "other.txt", "alpha\nbeta changed\n")
        write(patches / "0004-pending2.patch", git(agent, "diff", "--no-color", "--", "other.txt"))
        write(agent / "other.txt", "alpha\nbeta\n")

        write(agent / "extra.txt", "extra changed\n")
        extra_diff = git(agent, "diff", "--no-color", "--", "extra.txt")
        write(patches / "0005-shortfrom.patch", "From abcdef Mon Sep 17 00:00:00 2001\n" + extra_diff)
        write(agent / "extra.txt", "extra\n")

        conflict = (
            "From 0000000000000000000000000000000000000000 Mon Sep 17 00:00:00 2001\n"
            "From: T <t@example.invalid>\n"
            "Date: Mon, 1 Jan 2024 00:00:00 +0000\n"
            "Subject: [PATCH] conflict\n"
            "\n"
            "---\n"
            " hello.py | 2 +-\n"
            " 1 file changed, 1 insertion(+), 1 deletion(-)\n"
            "\n"
            "diff --git a/hello.py b/hello.py\n"
            "index 0000000..1111111 100644\n"
            "--- a/hello.py\n"
            "+++ b/hello.py\n"
            "@@ -1,3 +1,3 @@\n"
            " NOT IN FILE\n"
            "-line two\n"
            "+line two conflict\n"
            " line three\n"
        )
        write(patches / "0006-conflict.patch", conflict)

        for name in sorted(p.name for p in patches.iterdir()):
            shutil.copyfile(patches / name, ok_patches / name)
        (ok_patches / "0006-conflict.patch").unlink()

        cls.template_applied = Path(tempfile.mkdtemp(prefix="hermes-patches-applied-")) / "repo"
        shutil.copytree(repo, cls.template_applied)
        for name in ("0003-pending.patch", "0004-pending2.patch", "0005-shortfrom.patch"):
            git(cls.template_applied / "agent", "apply", str(ok_patches / name))

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(getattr(cls, "template", Path("/nonexistent")).parent, ignore_errors=True)
        shutil.rmtree(getattr(cls, "template_applied", Path("/nonexistent")).parent, ignore_errors=True)
        try:
            shutil.rmtree(Path(cls.exe).parent, ignore_errors=True)
        except Exception:
            pass

    def invoke(self, impl, root, template, args, default_dir=False, phone_cwd=False):
        agent = root / "agent"
        env = dict(os.environ)
        env["HERMES_AGENT_DIR"] = agent.as_posix()
        if impl == "original":
            if default_dir or phone_cwd:
                cwd = root / "phone"
                cmd = [self.bash, "hermes-patches.sh", *args]
            else:
                cwd = root
                cmd = [self.bash, "phone/hermes-patches.sh", *args]
            proc = subprocess.run(cmd, cwd=cwd, env=env, capture_output=True)
            out, err = norm(proc.stdout), norm(proc.stderr).replace("phone/hermes-patches.sh", "hermes-patches.sh")
        else:
            cwd = root / "phone" if phone_cwd else root
            proc = subprocess.run([str(self.exe), *args], cwd=cwd, env=env, capture_output=True)
            out, err = norm(proc.stdout), norm(proc.stderr)
        tree = (norm(git(agent, "diff").encode()), norm(git(agent, "status", "--porcelain").encode()))
        return (proc.returncode, out, err), tree

    def compare(self, label, args, default_dir=False, phone_cwd=False, applied=False):
        src = self.template_applied if applied else self.template
        got = {}
        trees = {}
        for impl in ("original", "blood"):
            root = Path(tempfile.mkdtemp(prefix=f"hermes-patches-{impl}-")) / "repo"
            shutil.copytree(src, root)
            try:
                got[impl], trees[impl] = self.invoke(impl, root, src, args, default_dir, phone_cwd)
            finally:
                shutil.rmtree(root.parent, ignore_errors=True)
        self.assertEqual(got["original"], got["blood"], f"{label}: output differs")
        self.assertEqual(trees["original"], trees["blood"], f"{label}: working tree differs")

    def test_status(self):
        self.compare("status default", ["status"], default_dir=True)
        self.compare("status default via empty args", ["", ""], default_dir=True)
        self.compare("status explicit", ["status", "hermes/patches"])
        self.compare("status ok dir", ["status", "hermes/patches-ok"])
        self.compare("status after all applied", ["status", "hermes/patches-ok"], applied=True)

    def test_apply(self):
        self.compare("apply conflict rolls back", ["apply", "hermes/patches"])
        self.compare("apply ok", ["apply", "hermes/patches-ok"])

    def test_revert(self):
        self.compare("revert baseline", ["revert", "hermes/patches"])
        self.compare("revert all applied", ["revert", "hermes/patches-ok"], applied=True)
        self.compare("revert all applied with conflict patch", ["revert", "hermes/patches"], applied=True)

    def test_unknown_command(self):
        self.compare("unknown command", ["bogus", "../hermes/patches"], phone_cwd=True)
        self.compare("unknown command explicit", ["bogus", "hermes/patches"])


if __name__ == "__main__":
    unittest.main()
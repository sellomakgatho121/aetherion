#!/usr/bin/env python3
"""Parity tests: the Blood port in tools/blood/release_gate matches tools/release-gate.sh.

Builds the Blood binary with `blood build release_gate -o ...` (or uses RELEASE_GATE_BLOOD_EXE) and a fake `gh` (a
small Blood program built in a temp workspace, put first on PATH) that answers the compare call with FAKE_COMPARE,
answers each runs call with the next line of FAKE_RUNS_FILE (the last line repeats, `|` separates runs, `-` is no
runs, `error` exits 1) and logs its arguments. Each case runs the script and the port with fresh runs, count and log
files and compares exit status, stdout, stderr, the gh calls and the number of runs calls: on-main and not-on-main
answers, failures of either call, failed/cancelled/completed runs, waiting through no-run and in-progress answers
(poll 0, and poll 1 with an advancing wait that sleeps a second) and extra arguments.
Documented differences not compared: a missing GITHUB_REPOSITORY or GITHUB_SHA prints `release-gate: <name> is not
set` in the port instead of bash's `${VAR:?}` error (both exit 1); numeric settings that are not numbers count as 0
in the port (bash prints an integer-expression error).
"""
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
SCRIPT = REPO / "tools" / "release-gate.sh"

FAKE_GH_SOURCE = r'''namespace fake_gh

fn env_or(name: str, default: str) -> str needs { std.sys.Env } {
    match std.sys.Env.var(name) {
        .Some(v) => if v.is_empty() { default.clone() } else { v },
        .None => default.clone(),
    }
}

fn parse_u64(s: str) -> u64 {
    let b: [u8] = s
    let v: u64 = 0
    let i: u64 = 0
    while i < b.len() && b[i] >= '0' && b[i] <= '9' {
        v = v * 10 + (b[i] - '0').to_u64()
        i += 1
    }
    v
}

fn append_log(line: str) needs { std.sys.Env, std.sys.Fs } fails { std.sys.IoError, std.Malformed } {
    match std.sys.Env.var("FAKE_GH_LOG") {
        .Some(path) => {
            if !path.is_empty() {
                let old: str = if std.sys.Fs.exists(path)? { std.sys.Fs.read_text(path)? } else { "" }
                let next: str = old
                next.push(line)
                next.push("\n")
                std.sys.write_text(path, next)?
            }
        }
        .None => {}
    }
}

fn split_lines(text: str) -> Vec<str> {
    let out: Vec<str> = Vec.new()
    let b: [u8] = text
    let n: u64 = b.len()
    let start: u64 = 0
    while start < n {
        let end: u64 = start
        while end < n && b[end] != '\n' { end += 1 }
        out.push(text[start..end].clone())
        if end < n { start = end + 1 } else { start = n }
    }
    out
}

fn write_line(value: str) needs { std.sys.Stdio } fails { std.sys.IoError } {
    std.sys.Stdio.write_out(value)?
    std.sys.Stdio.write_out("\n")?
}

fn emit_pipe_lines(value: str) needs { std.sys.Stdio } fails { std.sys.IoError } {
    let b: [u8] = value
    let start: u64 = 0
    let i: u64 = 0
    while i <= b.len() {
        if i == b.len() || b[i] == '|' {
            write_line(value[start..i].clone())?
            start = i + 1
        }
        i += 1
    }
}

fn fake(args: Vec<str>) -> u8 needs { std.sys.Env, std.sys.Fs, std.sys.Stdio } fails { std.sys.IoError, std.Malformed } {
    let line: str = ""
    let i: u64 = 0
    while i < args.len() {
        if i > 0 { line.push("\t") }
        line.push(args[i].clone())
        i += 1
    }
    append_log(line)?
    let endpoint: str = if args.len() > 1 { args[1].clone() } else { "" }
    if std.text.contains(endpoint, "/compare/") {
        let answer: str = env_or("FAKE_COMPARE", "")
        if answer == "error" { return 1 }
        write_line(answer)?
        return 0
    }
    if std.text.contains(endpoint, "/actions/workflows/ci.yml/runs") {
        let count_path: str = env_or("FAKE_COUNT", "")
        let n: u64 = if !count_path.is_empty() && std.sys.Fs.exists(count_path)? {
            parse_u64(std.sys.Fs.read_text(count_path)?) + 1
        } else { 1 }
        if !count_path.is_empty() {
            std.sys.write_text(count_path, "${n}")?
        }
        let runs_path: str = env_or("FAKE_RUNS_FILE", "")
        let content: str = if !runs_path.is_empty() && std.sys.Fs.exists(runs_path)? { std.sys.Fs.read_text(runs_path)? } else { "" }
        let lines: Vec<str> = split_lines(content)
        if lines.len() == 0 { return 0 }
        let idx: u64 = if n >= 1 && n <= lines.len() { n - 1 } else { lines.len() - 1 }
        let picked: str = lines[idx].clone()
        if picked == "error" { return 1 }
        if picked == "-" { return 0 }
        emit_pipe_lines(picked)?
        return 0
    }
    std.sys.Stdio.eprintln("fake gh: unexpected call: ${line}")
    2
}

pub fn main() -> u8 needs { std.sys.Env, std.sys.Fs, std.sys.Stdio } {
    let argv: Vec<str> = std.os.args()
    try {
        fake(argv)?
    } catch {
        std.sys.IoError { .. } => {
            std.sys.Stdio.eprintln("fake gh: I/O error")
            1
        }
        std.Malformed { .. } => {
            std.sys.Stdio.eprintln("fake gh: a file is not valid UTF-8")
            1
        }
    }
}
'''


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
    exe = os.environ.get("RELEASE_GATE_BLOOD_EXE")
    if exe:
        return Path(exe)
    blood = shutil.which("blood")
    if not blood:
        raise RuntimeError("blood is not on PATH; install Blood 0.0.28 or set RELEASE_GATE_BLOOD_EXE")
    target = dest_dir / ("release_gate.exe" if os.name == "nt" else "release_gate")
    proc = subprocess.run([blood, "build", "release_gate", "-o", str(target)], cwd=HERE / "blood",
                          capture_output=True, text=True)
    if proc.returncode != 0 or not target.exists():
        raise RuntimeError(f"blood build failed ({proc.returncode}):\n{proc.stdout}\n{proc.stderr}")
    return target


def build_fake_gh(bin_dir: Path):
    blood = shutil.which("blood")
    if not blood:
        raise RuntimeError("blood is not on PATH; install Blood 0.0.28")
    ws = bin_dir.parent / "fake-gh-ws"
    pkg = ws / "fake_gh"
    pkg.mkdir(parents=True)
    (ws / "workspace.blood").write_text('Workspace {\n    members: ["fake_gh"]\n    toolchain: "0.0.28"\n}\n', encoding="utf-8")
    (pkg / "package.blood").write_text('Package {\n    name: "fake_gh"\n    version: "0.1.0"\n    entry: "fake_gh.main"\n}\n', encoding="utf-8")
    (pkg / "main.blood").write_text(FAKE_GH_SOURCE, encoding="utf-8")
    bin_dir.mkdir(parents=True, exist_ok=True)
    target = bin_dir / ("gh.exe" if os.name == "nt" else "gh")
    proc = subprocess.run([blood, "build", "fake_gh", "-o", str(target)], cwd=ws, capture_output=True, text=True)
    if proc.returncode != 0 or not target.exists():
        raise RuntimeError(f"blood build fake_gh failed ({proc.returncode}):\n{proc.stdout}\n{proc.stderr}")
    return target


def norm(data):
    return data.decode("utf-8", "replace").replace("\r\n", "\n").replace("\r", "\n")


class ReleaseGateParity(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.bash = find_bash()
        if not cls.bash or not Path(cls.bash).exists():
            raise unittest.SkipTest("no bash found (set BASH)")
        cls.root = Path(tempfile.mkdtemp(prefix="release-gate-parity-"))
        cls.exe = build_blood(cls.root)
        cls.bin_dir = cls.root / "bin"
        build_fake_gh(cls.bin_dir)
        cls.base_env = os.environ.copy()
        for k in list(cls.base_env):
            ku = k.upper()
            if ku.startswith("FAKE_") or ku.startswith("GITHUB_") or ku.startswith("HM_GATE_"):
                del cls.base_env[k]
        found = False
        for k in list(cls.base_env):
            if k.upper() == "PATH":
                cls.base_env[k] = str(cls.bin_dir) + os.pathsep + cls.base_env[k]
                found = True
        if not found:
            cls.base_env["PATH"] = str(cls.bin_dir)

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(getattr(cls, "root", ""), ignore_errors=True)

    def run_one(self, impl, args, extra_env, runs, compare):
        work = Path(tempfile.mkdtemp(prefix="case-", dir=str(self.root))) / impl
        work.mkdir(parents=True)
        runs_file = work / "runs.txt"
        with open(runs_file, "w", encoding="utf-8", newline="\n") as fh:
            fh.write("".join(line + "\n" for line in runs))
        count_file = work / "count"
        log_file = work / "log"
        env = self.base_env.copy()
        env["GITHUB_REPOSITORY"] = "o/r"
        env["GITHUB_SHA"] = "abc123"
        env["FAKE_COMPARE"] = compare
        env["FAKE_RUNS_FILE"] = str(runs_file)
        env["FAKE_COUNT"] = str(count_file)
        env["FAKE_GH_LOG"] = str(log_file)
        env["HM_GATE_WAIT"] = "0"
        env["HM_GATE_START"] = "0"
        env["HM_GATE_POLL"] = "0"
        for k, v in extra_env.items():
            if v is None:
                env.pop(k, None)
            else:
                env[k] = v
        if impl == "sh":
            cmd = [self.bash, str(SCRIPT), *args]
        else:
            cmd = [str(self.exe), *args]
        proc = subprocess.run(cmd, cwd=str(work), env=env, capture_output=True, timeout=60)
        log = norm(log_file.read_bytes()) if log_file.exists() else ""
        count = count_file.read_text(encoding="utf-8").strip() if count_file.exists() else "<none>"
        return proc.returncode, norm(proc.stdout), norm(proc.stderr), log, count

    def run_pair(self, args=None, env=None, runs=None, compare="ahead"):
        args = list(args or [])
        env = dict(env or {})
        runs = list(runs if runs is not None else ["completed success"])
        res = {}
        for impl in ("sh", "blood"):
            res[impl] = self.run_one(impl, args, env, runs, compare)
        return res

    def check(self, name, args=None, env=None, runs=None, compare="ahead"):
        res = self.run_pair(args, env, runs, compare)
        labels = ("returncode", "stdout", "stderr", "gh calls", "runs calls")
        for i, label in enumerate(labels):
            if res["sh"][i] != res["blood"][i]:
                self.fail(f"{name}: {label} differs\nsh:    {res['sh'][i]!r}\nblood: {res['blood'][i]!r}")

    def test_fixed_answers(self):
        cases = [
            ("on main, CI passed", None, None, None, "ahead"),
            ("main's newest commit, CI passed", None, None, None, "identical"),
            ("failed run and passing re-run", None, None, ["completed failure|completed success"], "ahead"),
            ("success mixed with a queued run", None, None, ["queued |in_progress |completed success"], "ahead"),
            ("not on main (diverged)", None, None, None, "diverged"),
            ("not on main (behind)", None, None, None, "behind"),
            ("compare value not recognized", None, None, None, "weird"),
            ("compare value empty", None, None, None, ""),
            ("the compare call fails", None, None, None, "error"),
            ("CI failed", None, None, ["completed failure"], "ahead"),
            ("CI cancelled", None, None, ["completed cancelled"], "ahead"),
            ("first completed run wins", None, None, ["completed failure|completed cancelled"], "ahead"),
            ("completed with empty conclusion", None, None, ["completed "], "ahead"),
            ("no CI run", None, None, ["-"], "ahead"),
            ("CI still running when the wait ends", None, None, ["in_progress "], "ahead"),
            ("the runs call fails", None, None, ["error"], "ahead"),
            ("extra arguments are ignored", ["--verbose", "x"], None, None, "ahead"),
        ]
        for name, args, env, runs, compare in cases:
            with self.subTest(name=name):
                self.check(name, args, env, runs, compare)

    def test_waiting(self):
        self.check("waits for a run to appear and pass", env={"HM_GATE_WAIT": "5", "HM_GATE_START": "5"},
                   runs=["-", "in_progress ", "completed success"])
        self.check("waits, then the run fails", env={"HM_GATE_WAIT": "5", "HM_GATE_START": "5"},
                   runs=["in_progress ", "completed failure"])
        self.check("waits for a run that then fails", env={"HM_GATE_WAIT": "5", "HM_GATE_START": "5"},
                   runs=["-", "completed failure"])
        self.check("empty settings use the defaults", env={"HM_GATE_WAIT": "", "HM_GATE_START": "", "HM_GATE_POLL": ""})
        self.check("unset settings use the defaults", env={"HM_GATE_WAIT": None, "HM_GATE_START": None, "HM_GATE_POLL": None})
        self.check("negative wait fails without sleeping", env={"HM_GATE_WAIT": "-1"}, runs=["in_progress "])
        self.check("poll moves waited and sleeps", env={"HM_GATE_POLL": "1", "HM_GATE_WAIT": "1"}, runs=["in_progress "])
        self.check("poll moves waited for a missing run", env={"HM_GATE_POLL": "1", "HM_GATE_START": "1", "HM_GATE_WAIT": "5"},
                   runs=["-"])

    def test_missing_env(self):
        expected = {
            "GITHUB_REPOSITORY missing": ({"GITHUB_REPOSITORY": None}, "release-gate: GITHUB_REPOSITORY is not set\n"),
            "GITHUB_REPOSITORY empty": ({"GITHUB_REPOSITORY": ""}, "release-gate: GITHUB_REPOSITORY is not set\n"),
            "GITHUB_SHA missing": ({"GITHUB_SHA": None}, "release-gate: GITHUB_SHA is not set\n"),
            "GITHUB_SHA empty": ({"GITHUB_SHA": ""}, "release-gate: GITHUB_SHA is not set\n"),
        }
        for name, (env, want_err) in expected.items():
            with self.subTest(name=name):
                res = self.run_pair(env=env)
                sh, blood = res["sh"], res["blood"]
                self.assertEqual(sh[0], 1)
                self.assertEqual(blood[0], 1)
                self.assertEqual(sh[1], "")
                self.assertEqual(blood[1], "")
                self.assertEqual(sh[3], "")
                self.assertEqual(blood[3], "")
                self.assertEqual(sh[4], "<none>")
                self.assertEqual(blood[4], "<none>")
                self.assertEqual(blood[2], want_err)
                self.assertIn("GITHUB_REPOSITORY" if "REPOSITORY" in name else "GITHUB_SHA", sh[2])


if __name__ == "__main__":
    unittest.main(verbosity=2)
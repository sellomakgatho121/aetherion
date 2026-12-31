#!/usr/bin/env python3
"""Parity tests: the Blood port in tools/blood/stats matches tools/stats.sh.

Builds the Blood binary with `blood build stats -o ...` (or uses STATS_BLOOD_EXE) and a fake `gh` (a small Blood program
built in a temp workspace, put first on PATH), then compares exit status, stdout, stderr, the gh arguments logged and
every file left under the --append DIR: no data, custom HM_REPO and releases/star/clone/view answers, a fresh store, a
nested store, an empty existing store, repeated appends that replace today's stats line and merge traffic by date
(replacing older rows and keeping the other kind's counts), a headerless stats.csv, a stats.csv without a final
newline, and a failing gh call before the append and midway through it (after stats.csv is written).
Documented differences not compared: a missing --append DIR argument prints the plain usage line in the port instead of
bash's ${2:?} error text (both exit 1), and a missing gh is one error line with exit 1 (bash's exit 127).
"""
import datetime
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
SCRIPT = REPO / "tools" / "stats.sh"

FAKE_GH_SOURCE = r'''namespace fake_gh

fn env_or(name: str, default: str) -> str needs { std.sys.Env } {
    match std.sys.Env.var(name) {
        .Some(v) => if v.is_empty() { default.clone() } else { v },
        .None => default.clone(),
    }
}

fn parse_u8(s: str) -> u8 {
    let b: [u8] = s
    let v: u64 = 0
    let i: u64 = 0
    while i < b.len() && b[i] >= '0' && b[i] <= '9' {
        v = v * 10 + (b[i] - '0').to_u64()
        i += 1
    }
    if v > 255 { 255 } else { v.to_u8() }
}

fn append_log(line: str) needs { std.sys.Env, std.sys.Fs } fails { std.sys.IoError, std.Malformed } {
    match std.sys.Env.var("FAKE_GH_LOG") {
        .Some(path) => {
            if !path.is_empty() {
                let has: bool = std.sys.Fs.exists(path)?
                let old: str = if has { std.sys.Fs.read_text(path)? } else { "" }
                let next: str = old
                next.push(line)
                next.push("\n")
                std.sys.write_text(path, next)?
            }
        }
        .None => {}
    }
}

fn emit_lines(value: str) needs { std.sys.Stdio } fails { std.sys.IoError } {
    if value == "-" { return }
    let b: [u8] = value
    let start: u64 = 0
    let i: u64 = 0
    while i <= b.len() {
        if i == b.len() || b[i] == '|' {
            std.sys.Stdio.write_out(value[start..i].clone())?
            std.sys.Stdio.write_out("\n")?
            start = i + 1
        }
        i += 1
    }
}

fn emit_line(value: str) needs { std.sys.Stdio } fails { std.sys.IoError } {
    std.sys.Stdio.write_out(value)?
    std.sys.Stdio.write_out("\n")?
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
    let endpoint: str = ""
    let jq: str = ""
    let j: u64 = 1
    while j < args.len() {
        if args[j] == "--jq" && j + 1 < args.len() {
            jq = args[j + 1].clone()
            j += 2
        } else if args[j] == "--paginate" {
            j += 1
        } else {
            endpoint = args[j].clone()
            j += 1
        }
    }
    let kind: str = ""
    if std.text.ends_with(endpoint, "/releases") {
        kind = "releases"
    } else if std.text.ends_with(endpoint, "/traffic/clones") {
        if std.text.contains(jq, ".clones[]") { kind = "clones_daily" } else { kind = "clones" }
    } else if std.text.ends_with(endpoint, "/traffic/views") {
        if std.text.contains(jq, ".views[]") { kind = "views_daily" } else { kind = "views" }
    } else if std.text.starts_with(endpoint, "repos/") {
        kind = "repo"
    }
    if kind.is_empty() {
        std.sys.Stdio.eprintln("fake gh: unexpected call: ${line}")
        return 2
    }
    let fail: str = env_or("FAKE_GH_FAIL", "")
    if !fail.is_empty() && fail == kind {
        std.sys.Stdio.eprintln(env_or("FAKE_GH_FAIL_MSG", "gh: fake failure"))
        return parse_u8(env_or("FAKE_GH_FAIL_CODE", "1"))
    }
    if kind == "releases" {
        emit_lines(env_or("FAKE_GH_RELEASES", "10|5"))?
    } else if kind == "repo" {
        emit_line(env_or("FAKE_GH_REPO", "12,3"))?
    } else if kind == "clones" {
        emit_line(env_or("FAKE_GH_CLONES", "20,7"))?
    } else if kind == "views" {
        emit_line(env_or("FAKE_GH_VIEWS", "30,8"))?
    } else if kind == "clones_daily" {
        emit_lines(env_or("FAKE_GH_CLONES_DAILY", "C 2026-12-30 5 2|C 2026-12-29 4 1"))?
    } else if kind == "views_daily" {
        emit_lines(env_or("FAKE_GH_VIEWS_DAILY", "V 2026-12-30 7 3|V 2026-12-29 6 2"))?
    }
    0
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
    exe = os.environ.get("STATS_BLOOD_EXE")
    if exe:
        return Path(exe)
    blood = shutil.which("blood")
    if not blood:
        raise RuntimeError("blood is not on PATH; install Blood 0.0.28 or set STATS_BLOOD_EXE")
    target = dest_dir / ("stats.exe" if os.name == "nt" else "stats")
    proc = subprocess.run([blood, "build", "stats", "-o", str(target)], cwd=HERE / "blood",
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


def snapshot(root: Path):
    out = {}
    if not root.exists():
        return out
    for p in sorted(root.rglob("*")):
        rel = p.relative_to(root).as_posix()
        out[rel] = "<dir>" if p.is_dir() else norm(p.read_bytes())
    return out


def write(path: Path, text: str):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(text.encode("utf-8"))


class StatsParity(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.bash = find_bash()
        if not cls.bash or not Path(cls.bash).exists():
            raise unittest.SkipTest("no bash found (set BASH)")
        cls.root = Path(tempfile.mkdtemp(prefix="stats-parity-"))
        cls.exe = build_blood(cls.root)
        cls.bin_dir = cls.root / "bin"
        build_fake_gh(cls.bin_dir)
        cls.base_env = os.environ.copy()
        for k in list(cls.base_env):
            if k.upper().startswith("FAKE_GH_") or k.upper() in ("HM_REPO", "HERMES_AGENT_DIR"):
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

    def run_one(self, impl, args, cwd, env_extra, log_path):
        env = self.base_env.copy()
        env["FAKE_GH_LOG"] = str(log_path)
        env.update(env_extra)
        if impl == "sh":
            cmd = [self.bash, str(SCRIPT), *args]
        else:
            cmd = [str(self.exe), *args]
        proc = subprocess.run(cmd, cwd=str(cwd), env=env, capture_output=True)
        log = norm(log_path.read_bytes()) if log_path.exists() else ""
        return proc.returncode, norm(proc.stdout), norm(proc.stderr), snapshot(cwd), log

    def run_pair(self, args, env_extra=None, setup=None):
        env_extra = dict(env_extra or {})
        base = Path(tempfile.mkdtemp(prefix="case-", dir=str(self.root)))
        res = {}
        for impl in ("sh", "blood"):
            d = base / impl
            d.mkdir()
            if setup:
                setup(d)
            res[impl] = self.run_one(impl, args, d, env_extra, base / (impl + ".log"))
        return res

    def check(self, name, args, env_extra=None, setup=None):
        res = self.run_pair(args, env_extra, setup)
        labels = ("returncode", "stdout", "stderr", "files", "gh calls")
        for i, label in enumerate(labels):
            if res["sh"][i] != res["blood"][i]:
                self.fail(f"{name}: {label} differs\nsh:    {res['sh'][i]!r}\nblood: {res['blood'][i]!r}")

    def test_usage(self):
        self.check("unknown option", ["--bogus"])
        self.check("empty first argument", [""])
        for args in (["--append"], ["--append", ""]):
            with self.subTest(args=args):
                res = self.run_pair(args)
                sh, blood = res["sh"], res["blood"]
                self.assertEqual(sh[0], 1)
                self.assertEqual(blood[0], 1)
                self.assertEqual(sh[1], "")
                self.assertEqual(blood[1], "")
                self.assertEqual(sh[3], {})
                self.assertEqual(blood[3], {})
                self.assertEqual(sh[4], "")
                self.assertEqual(blood[4], "")
                self.assertEqual(blood[2], "usage: tools/stats.sh [--append DIR]\n")

    def test_read_only(self):
        case = [
            ("defaults", [], {}),
            ("custom repo and numbers", [], {"HM_REPO": "acme/widget", "FAKE_GH_RELEASES": "3|4|0",
                                               "FAKE_GH_REPO": "9,2", "FAKE_GH_CLONES": "11,3", "FAKE_GH_VIEWS": "22,6"}),
            ("empty releases", [], {"FAKE_GH_RELEASES": "-"}),
            ("odd releases", [], {"FAKE_GH_RELEASES": "10||5|abc|7x"}),
            ("spaced releases", [], {"FAKE_GH_RELEASES": " 7|8 "}),
            ("fail releases", ["--append", "store"], {"FAKE_GH_FAIL": "releases", "FAKE_GH_FAIL_CODE": "7",
                                                       "FAKE_GH_FAIL_MSG": "gh: releases broke"}),
            ("fail repo", [], {"FAKE_GH_FAIL": "repo", "FAKE_GH_FAIL_CODE": "4", "FAKE_GH_FAIL_MSG": "gh: repo broke"}),
            ("fail clones", ["--append", "store"], {"FAKE_GH_FAIL": "clones", "FAKE_GH_FAIL_CODE": "3",
                                                     "FAKE_GH_FAIL_MSG": "gh: clones broke"}),
            ("fail views", ["--append", "store"], {"FAKE_GH_FAIL": "views", "FAKE_GH_FAIL_CODE": "6",
                                                    "FAKE_GH_FAIL_MSG": "gh: views broke"}),
        ]
        for name, args, env in case:
            with self.subTest(name=name):
                self.check(name, args, env)

    def test_append_fresh(self):
        self.check("fresh store", ["--append", "store"])
        self.check("nested store", ["--append", "a/b/store"])
        self.check("empty existing files", ["--append", "store"],
                   setup=lambda d: (write(d / "store" / "stats.csv", ""), write(d / "store" / "traffic-daily.csv", "")))
        self.check("empty traffic days", ["--append", "store"],
                   {"FAKE_GH_CLONES_DAILY": "-", "FAKE_GH_VIEWS_DAILY": "-", "FAKE_GH_RELEASES": "-"})

    def test_append_merge(self):
        today = datetime.date.today().strftime("%Y-%m-%d")
        header = "date,apk_downloads_total,clones_14d,clones_unique_14d,views_14d,views_unique_14d,stars,forks\n"
        daily_header = "date,clones,clones_unique,views,views_unique\n"

        def existing(d):
            write(d / "store" / "stats.csv",
                  header + "2026-12-29,1,2,3,4,5,6,7\n" + today + ",9,9,9,9,9,9,9\n"
                  "2026-12-30,8,8,8,8,8,8,8\n2026-12-310,7,7,7,7,7,7,7")
            write(d / "store" / "traffic-daily.csv",
                  daily_header + "2026-12-30,1,1,1,1\n2026-12-28,9,9,9,9\n2026-12-30,2,2,2,2\n2026-12-29,0,0,0,0\n")

        self.check("existing rows and files", ["--append", "store"], None, existing)
        self.check("clones update keeps old views", ["--append", "store"], {"FAKE_GH_VIEWS_DAILY": "-"}, existing)
        self.check("views update keeps old clones", ["--append", "store"], {"FAKE_GH_CLONES_DAILY": "-"}, existing)
        self.check("headerless stats file", ["--append", "store"], None,
                   lambda d: write(d / "store" / "stats.csv", "2020-01-01,a,b,c\n"))
        self.check("traffic without final newline", ["--append", "store"], None,
                   lambda d: write(d / "store" / "traffic-daily.csv", daily_header + "2026-12-28,1,1,1,1"))

    def test_append_failure_midway(self):
        def existing(d):
            write(d / "store" / "stats.csv",
                  "date,apk_downloads_total,clones_14d,clones_unique_14d,views_14d,views_unique_14d,stars,forks\n"
                  "2026-12-30,1,2,3,4,5,6,7\n")
            write(d / "store" / "traffic-daily.csv",
                  "date,clones,clones_unique,views,views_unique\n2026-12-28,9,9,9,9\n")

        self.check("fail clones_daily on a fresh store", ["--append", "store"],
                   {"FAKE_GH_FAIL": "clones_daily", "FAKE_GH_FAIL_CODE": "5", "FAKE_GH_FAIL_MSG": "gh: clones daily broke"})
        self.check("fail views_daily on an existing store", ["--append", "store"],
                   {"FAKE_GH_FAIL": "views_daily", "FAKE_GH_FAIL_CODE": "3", "FAKE_GH_FAIL_MSG": "gh: views daily broke"},
                   existing)


if __name__ == "__main__":
    unittest.main(verbosity=2)
# Blood tools (`tools/blood/`)

Developer tools in this repository written in [Blood](https://github.com/anomalyco/blood), pinned to 0.0.28 in
`workspace.blood`. Blood is the language for new standalone tools and CLIs here; the existing Python and shell tools
stay as they are until ported one at a time.

## Layout

- `workspace.blood`: the Blood workspace (`members: ["changelog", "version_code", "ci_changes", "check_verified", "check_attribution", "hermes_patches", "stats", "release_gate", "device_lock"]`, `toolchain: "0.0.28"`).
- `changelog/`: the full port of `tools/changelog.py` (`check`, `show`, `release`, `page`, same output and exit
  codes). `changelog.blood` is the program, `changelog_tests.blood` its tests.
- `version_code/`: the port of `tools/version-code.sh` (`a.b.c` -> Android versionCode, same output and exit codes).
  `main.blood` is the program, `version_code_tests.blood` its tests.
- `ci_changes/`: the port of `tools/ci-changes.sh` (changed paths on stdin -> `web=`, `contract=`, `patches=` lines,
  same output and exit codes). `main.blood` is the program, `ci_changes_tests.blood` its tests.
- `check_verified/`: the port of `tools/check-verified.sh` (commits in a git range whose message has no `Verified:` line,
  `--enforce` exits 1; same output and exit codes). `main.blood` is the program, `check_verified_tests.blood` its tests.
  It reads `HM_REPO_DIR` when set and the current directory otherwise.
- `check_attribution/`: the port of `tools/check-attribution.sh` (commits in a git range or records on `--stdin` that
  credit an AI tool in the author, the committer or a message line; same output and exit codes). `main.blood` is the
  program, `check_attribution_tests.blood` its tests. It runs in the current directory (the original starts in the
  checkout the script lives in); message text goes through the same `printf %b` escapes (`expand_b`).
- `hermes_patches/`: the port of `phone/hermes-patches.sh` (status, apply or revert `hermes/patches/*.patch` on the
  Hermes checkout `HERMES_AGENT_DIR`, default `$HOME/.hermes/hermes-agent`; same output and exit codes). `main.blood`
  is the program, `hermes_patches_tests.blood` its tests. The default patch dir is `hermes/patches` under the current
  directory (the script resolves it from its own location). Documented differences: a missing patch dir or checkout
  prints one error line instead of bash's `cd` error (both exit 1); an empty patch dir is an empty list (bash keeps the
  literal glob and reports `conflict *.patch` with sed's read error); the usage line names `hermes-patches.sh`
  whatever the script path was.
- `stats/`: the port of `tools/stats.sh` (a read-only `gh api` snapshot line: APK download total, 14-day clones/views, stars and forks; `--append DIR` updates `DIR/stats.csv` and merges `DIR/traffic-daily.csv` by date; `HM_REPO` overrides the repo; same output, exit codes and files). `main.blood` is the program, `stats_tests.blood` its tests. Documented differences: a missing `--append DIR` prints the plain usage line instead of bash's `${2:?}` error (both exit 1); a missing `gh` is one error line with exit 1 (bash's exit 127).
- `release_gate/`: the port of `tools/release-gate.sh` (the check `release.yml`'s gate job runs before building: the tagged commit `GITHUB_SHA` must be on `main` and the CI workflow must have passed on it, waiting up to `HM_GATE_WAIT`/`HM_GATE_START` seconds and polling every `HM_GATE_POLL`; same output and exit codes). `main.blood` is the program, `release_gate_tests.blood` its tests. Documented differences: a missing `GITHUB_REPOSITORY` or `GITHUB_SHA` prints `release-gate: <name> is not set` instead of bash's `${VAR:?}` error (both exit 1); numeric settings that are not numbers count as 0 (bash's `[` reports an integer-expression error); a missing `gh` is treated as a failed call (same exit 1 and reason, without bash's command-not-found line).
- `device_lock/`: the port of `tools/device-lock.sh` (one session at a time per phone or emulator: `hold`, `release`, `run`, `status` with self-expiring directory locks under `HM_DEVICE_LOCKS`, default `~/.cache/hermes-mobile/device-locks`; same output and exit codes, including 75 when busy). `main.blood` is the program, `device_lock_tests.blood` its tests. Documented differences: an empty SERIAL or WHO prints `device-lock: <NAME> must not be empty` instead of bash's `${1:?}` error (both exit 1); an invalid octal MINUTES prints `device-lock: invalid octal MINUTES` instead of bash's value-too-great-for-base error (both exit 1); an oversized MINUTES omits bash's integer-expected stderr line (both exit 2); a missing `run` command omits bash's command-not-found line (both exit 127).

## Commands (run from `tools/blood`)

    blood check
    blood lint
    blood test
    blood build changelog -o build/changelog
    blood build version_code -o build/version_code
    blood build ci_changes -o build/ci_changes
    blood build check_verified -o build/check_verified
    blood build check_attribution -o build/check_attribution
    blood build hermes_patches -o build/hermes_patches
    blood build stats -o build/stats
    blood build release_gate -o build/release_gate
    blood build device_lock -o build/device_lock

Always pass `-o` when building a binary: without it, Blood names the output after the package in the workspace root,
which is the package folder (on Windows it adds `.exe`, which is why it happens to work there).
`tools/blood/build/` is ignored by `.gitignore`. Native builds and tests need Clang 16+ and a linker: on Windows,
LLVM (`clang`, `lld-link`), MSVC C++ Build Tools and the Windows SDK; on Linux, Clang. `blood test --engine vm` cannot run
`changelog_tests.blood` (the tests use host-backed layers `SystemFs`, `Env.Test`, `Stdio.Capture`, which the VM engine
refuses). Use the default native engine.

## Parity tests

- `tools/test_changelog_parity.py`: builds `changelog` and runs it beside `tools/changelog.py` on the same fixture
  repositories, comparing exit status, stdout, stderr and the files left behind. Intentional differences, not compared
  as text: usage is one line on stderr (Python prints its docstring to stdout), both exit 2; I/O errors print
  `changelog: I/O error` (Python shows a traceback), both exit 1; `--root DIR` with a current-directory default root
  replaces the Python module's script-relative root.
- `tools/test_version_code_parity.py`: builds `version_code` and compares exit status, stdout and stderr with
  `tools/version-code.sh` over the script's cases and edge cases (no argument is the documented difference: bash's
  `set -u` prints an unbound-variable error, the Blood port prints the invalid-format message; both exit 1).
- `tools/test_ci_changes_parity.py`: builds `ci_changes` and feeds it the same stdin bytes as `tools/ci-changes.sh`,
  comparing exit status, stdout and stderr (including lines without a trailing newline, which bash `read` ignores).
- `tools/test_check_verified_parity.py`: builds `check_verified` and a temp git repository (stamped, unstamped,
  empty-stamp, indented, inline-mention, tab and merge commits) and compares exit status, stdout and stderr with
  `tools/check-verified.sh` for report and `--enforce` runs over several ranges. Needs `git`.
- `tools/test_check_attribution_parity.py`: builds `check_attribution`, copies the original script into a temp git
  repository's `tools/` (the script starts in `$(dirname "$0")/..`) and compares exit status, stdout and stderr with
  git ranges (including invalid and empty ones) and `--stdin` records covering author, committer and message credits,
  `printf %b` escapes, control bytes, tabs, Unicode and a merge. One documented difference: bash warns on stderr when
  `printf %b` sees `\x` without a hex digit; the port stays quiet. Needs `git` and `bash`.
- `tools/test_hermes_patches_parity.py`: builds `hermes_patches` and a temp git repository (a fake Hermes checkout with
  upstream, applied, pending, pending-2, short-`From` and conflicting patches under `hermes/patches`, plus a
  conflict-free `hermes/patches-ok`) and compares exit status, stdout, stderr, `git diff` and
  `git status --porcelain` with `phone/hermes-patches.sh` for status, apply (conflict rollback and success), revert
  and an unknown command, with the default and an explicit patch dir. The script is copied into a `phone/` folder in
  the temp repository so its script-relative default patch dir equals the port's current-directory default. The
  documented differences above are not compared. Needs `git` and `bash`.
- `tools/test_stats_parity.py`: builds `stats` and a fake `gh` (a temp Blood program on PATH reading `FAKE_GH_*` answers
  and failures and logging its calls), then compares exit status, stdout, stderr, the files under the `--append`
  directory and the logged `gh` calls with `tools/stats.sh` over usage errors, read-only snapshots, fresh and empty
  stores, same-day replacement, traffic merges and failing `gh` calls. The documented differences above are not
  compared. Needs `bash`.
- `tools/test_release_gate_parity.py`: builds `release_gate` and a fake `gh` (a temp Blood program on PATH answering
  the compare and runs calls from `FAKE_COMPARE` and a `FAKE_RUNS_FILE` of lines, logging its calls) and compares exit
  status, stdout, stderr, the logged `gh` calls and the runs call count with `tools/release-gate.sh` over fixed
  answers, waits (`HM_GATE_POLL=1` sleeps a second), empty or unset settings, extra arguments and missing
  `GITHUB_REPOSITORY`/`GITHUB_SHA`. The documented differences above are not compared. Needs `bash`.
- `tools/test_device_lock_parity.py`: builds `device_lock` and runs it beside `tools/device-lock.sh` against seeded lock folders (exit status, stdout, stderr, `run`'s marker file and the resulting owner files; epochs are compared within a small wall-clock window). Covers status, hold, release, `run`, usage errors and empty SERIAL/WHO. The documented differences above are not compared verbatim. Needs `bash`.

`tools/check.sh blood` and CI's `blood` job run the Blood checks, builds and all parity tests. On Windows the parity
tests need a real bash (Git Bash; set `BASH` if it is not found), while `blood check`, `blood lint` and `blood test`
only need Blood + Clang/lld-link + MSVC.
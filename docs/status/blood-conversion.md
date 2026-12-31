# Blood conversion

**State**: Phase 1 in progress — 2026-12-31. Conversion plan and inventory are in
[docs/plans/15-blood-conversion.md](../plans/15-blood-conversion.md). `tools/blood` workspace is green
(`blood check`, `blood lint`, `blood test` 54/54; nine ports with parity tests + CI `blood` job).

Phase 0 results (2026-12-31):
- Android NDK `30.0.16248370` installed (`ANDROID_NDK_HOME` / `ANDROID_HOME`); Android SDK has platform 36/37,
  build-tools 35/36, JDK 21.
- **Android `cdylib` spike passed**: `blood build <pkg> --target android-arm64 --emit cdylib -o libspike.so`
  produced an ELF64 AArch64 `SharedObject` (81,232 bytes) exporting `Java_Spike_add` plus the Blood runtime trap/thread
  symbols. `@export` names need a matching `ffi: Ffi { symbols: [...] }` in `package.blood`.
- **JNI spike passed (host)**: the same C ABI compiled for `windows-x64` (`spike.dll`) was loaded from a Java class and
  `native int add(int, int)` returned `42` for `add(20, 22)`.
- **Wasm spike passed**: `blood build <pkg> --target wasm32-unknown-unknown --emit cdylib -o add.wasm` produced a
  module that Node instantiated; exports include `memory`, `blood_alloc`, `blood_free`, `blood_add` and
  `blood_add(2n, 3n) → 5n`.
- **Workspace local deps passed**: `.Path { path: "../core" }` + `namespace core` in a workspace; `blood check` and
  `blood test` (1/1) pass.
- **Open**: `linux-arm64` cross-build from this Windows host needs an aarch64 glibc sysroot (Clang linker cannot find
  `Scrt1.o`/`libc`); verify in Linux CI or with `BLOOD_CC` wrapping Clang with `--sysroot=<aarch64-sysroot>`.
- Decisions recorded in `docs/decisions/`:
  [Android shim boundary](../decisions/blood-android-shim-boundary.md),
  [Hermes plugin boundary](../decisions/blood-hermes-plugin-boundary.md),
  [WebView UI path](../decisions/blood-webview-ui-path.md),
  [relay path](../decisions/blood-relay-path.md),
  [workspace layout](../decisions/blood-workspace-layout.md).

Phase 1 (in progress, 2026-12-31):
- Ported `tools/version-code.sh` to `tools/blood/version_code/` (unit tests 15; parity test `tools/test_version_code_parity.py`, 29 cases + documented no-arg difference).
- Ported `tools/ci-changes.sh` to `tools/blood/ci_changes/` (unit tests; parity test `tools/test_ci_changes_parity.py`, 38 stdin cases including unterminated final line).
- Ported `tools/check-verified.sh` to `tools/blood/check_verified/` (unit tests 3; parity test `tools/test_check_verified_parity.py`, 17 ranges in a temp git repository; runs `git` through `std.sys.Process`).
- Ported `tools/check-attribution.sh` to `tools/blood/check_attribution/` (unit tests 11; parity test `tools/test_check_attribution_parity.py`, 8 git ranges and 29 `--stdin` cases in a temp git repository; `printf %b` escapes ported as `expand_b`; documented difference: bash warns on stderr for `\x` without a hex digit, the port stays quiet).
- Ported `phone/hermes-patches.sh` to `tools/blood/hermes_patches/` (unit tests 3; parity test `tools/test_hermes_patches_parity.py`, 11 cases across status, apply (conflict rollback and success), revert and an unknown command in a temp git repository, comparing exit status, output and working tree). Documented differences: missing patch dir or checkout prints one error line, an empty patch dir is an empty list (bash's literal glob plus sed error), and the usage line names `hermes-patches.sh` whatever the script path was.
- Ported `tools/stats.sh` to `tools/blood/stats/` (unit tests 7; parity test `tools/test_stats_parity.py`, 24 cases across usage, read-only snapshots, fresh and empty stores, same-day replacement, traffic merges and gh failures in a temp store with a fake `gh` built in Blood, comparing exit status, output, files and gh calls). Documented differences: a missing `--append DIR` prints the plain usage line instead of bash's `${2:?}` error (both exit 1), and a missing `gh` is one error line with exit 1 (bash's 127).
- Ported `tools/release-gate.sh` to `tools/blood/release_gate/` (unit tests 4; parity test `tools/test_release_gate_parity.py`, 29 cases across fixed answers, waits, empty/unset settings and missing environment in a temp workspace with a fake `gh` built in Blood, comparing exit status, output, gh calls and runs call count). Documented differences: a missing `GITHUB_REPOSITORY` or `GITHUB_SHA` prints `release-gate: <name> is not set` instead of bash's `${VAR:?}` error (both exit 1), numeric settings that are not numbers count as 0, and a missing `gh` is a failed call (same exit 1 and reason, without bash's command-not-found line).
- Ported `tools/device-lock.sh` to `tools/blood/device_lock/` (unit tests 6; parity test `tools/test_device_lock_parity.py`, 44 cases across status, hold, release, `run`, usage errors and empty SERIAL/WHO in fresh seeded lock folders, comparing exit status, output, `run`'s marker and owner files). Documented differences: an empty SERIAL or WHO prints `device-lock: <NAME> must not be empty` instead of bash's `${1:?}` error; an invalid octal MINUTES prints `device-lock: invalid octal MINUTES` instead of bash's value-too-great-for-base error; an oversized MINUTES omits bash's integer-expected stderr line; a missing `run` command omits bash's command-not-found line.
- Workspace gate: `blood check`, `blood lint`, `blood test` pass (54 tests); all nine binaries build (`changelog`, `version_code`, `ci_changes`, `check_verified`, `check_attribution`, `hermes_patches`, `stats`, `release_gate`, `device_lock`). Wired builds + parity tests into `tools/check.sh` blood group and CI `blood` job; spec 07-01/07-02/07-04 updated.

**Next**: continue Phase 1 — port the next small test-covered tools (e.g. `phone/keep_note.py`, `tools/devtoken.py`); finish `linux-arm64` sysroot/CI verification; open/merge the PR for the branch.

**Needs a real phone**: Android shell (Phase 4), Hermes plugin runtime (Phase 3), phone-side scripts (Phase 2) and
WebView UI (Phase 5).

**Links**: [plan](../plans/15-blood-conversion.md) · [Blood tools instructions](../../tools/blood/AGENTS.md) ·
[SPEC](../SPEC.md) · [processes and ports](../spec/02-01-processes-and-ports.md)
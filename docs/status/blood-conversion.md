# Blood conversion

**State**: Phase 0 in progress — 2026-12-31. Conversion plan and inventory are in
[docs/plans/15-blood-conversion.md](../plans/15-blood-conversion.md). `tools/blood` changelog port remains green
(`blood check`, `blood lint`, `blood test` 12/12; parity test + CI `blood` job).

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

**Next**: finish `linux-arm64` sysroot/CI verification, review/merge the plan + Phase 0 docs, then start Phase 1
(port remaining developer tools/CLIs to Blood using the `tools/blood/changelog` parity pattern), beginning with the
small, test-covered scripts (e.g. `phone/keep_note.py`, `tools/devtoken.py`).

**Needs a real phone**: Android shell (Phase 4), Hermes plugin runtime (Phase 3), phone-side scripts (Phase 2) and
WebView UI (Phase 5).

**Links**: [plan](../plans/15-blood-conversion.md) · [Blood tools instructions](../../tools/blood/AGENTS.md) ·
[SPEC](../SPEC.md) · [processes and ports](../spec/02-01-processes-and-ports.md)
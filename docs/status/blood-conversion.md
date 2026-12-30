# Blood conversion

**State**: Planning — 2026-12-31. Conversion plan and full inventory written in
[docs/plans/15-blood-conversion.md](../plans/15-blood-conversion.md). Baseline: `tools/blood` workspace
already ports `tools/changelog.py` (`blood check`, `blood lint`, `blood test` pass 12/12; parity test and CI
`blood` job in place). Blood 0.0.28 toolchain, Blood CLI suite and `blood-scanner` are installed on the dev
machine. No app code converted beyond `tools/blood/changelog`; Android NDK not installed yet.

**Next**: Phase 0 — confirm branch base, install Android NDK (API 28+), run build spikes (`android-arm64`
cdylib + JNI, `linux-arm64` in proot Debian, `wasm32` in WebView/Worker), verify Blood workspace local
package sharing, record decisions under `docs/decisions/`, then start Phase 1 (tools/CLI parity ports).

**Needs a real phone**: Android shell (Phase 4), Hermes plugin runtime (Phase 3), phone-side scripts
(Phase 2) and WebView UI (Phase 5).

**Links**: [plan](../plans/15-blood-conversion.md) · [Blood tools instructions](../../tools/blood/AGENTS.md) ·
[SPEC](../SPEC.md) · [processes and ports](../spec/02-01-processes-and-ports.md)
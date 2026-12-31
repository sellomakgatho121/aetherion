# Blood conversion: app runtime code lives in a root `blood/` workspace; developer CLIs stay in `tools/blood`

**Decided:** 2026-12-31, for the Blood conversion ([plan 15](../plans/15-blood-conversion.md)).

The repo already has `tools/blood/` (workspace with the `changelog` port) for developer tools. App runtime code needs a
home that matches the existing conventions and can hold multiple targets (native `linux-arm64`, `android-arm64`,
`wasm32`).

**So:**

- Add a root `blood/` workspace pinned to `0.0.28` (`blood/workspace.blood`) with members `core`, `web-core`,
  `plugin-core`, `android-core`, `relay` and app CLI ports; `tools/blood/` keeps developer tools and the existing CI
  `blood` job.
- Local packages use workspace path deps and explicit namespaces:
  `Dep { name: "core", source: .Path { path: "../core" } }` + `namespace core` (verified with `blood check` and
  `blood test` in Phase 0).
- Every member declares `caps` and stays on the pinned toolchain; new standalone tools still start in `tools/blood/`
  per `tools/blood/AGENTS.md`.
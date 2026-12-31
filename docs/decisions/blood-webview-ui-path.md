# Blood conversion: WebView page keeps a minimal HTML/JS boot; Blood compiles to `wasm32` and the UI path is decided at Phase 5B

**Decided:** 2026-12-31, for the Blood conversion ([plan 15](../plans/15-blood-conversion.md)).

The app's interface is a React 19 + Vite WebView page. WebView requires an HTML document and DOM APIs, which Blood
targets only indirectly through WebAssembly. Blood 0.0.28 builds `wasm32-unknown-unknown` (`--emit cdylib`) with
`wasm-ld`.

**So:**

- Phase 5A: pure logic modules from `web/src/*.ts` move to `blood/web-core`, compiled to `wasm32` (`--emit cdylib`,
  exports + `memory`/`blood_alloc`/`blood_free`), called through a thin JS bridge; React remains the UI shell while
  each module's vitest and Playwright checks stay green.
- Phase 5B: the UI rewrite path is decided then, with a spike on emulator + real phone, between `ui.web`, Bone Native
  (independent, early Android UI framework), or a generated Blood-wasm DOM layer. React stays the reference
  implementation until parity; no screen is removed before its replacement passes the e2e checks.
- The only JS permanently allowed at the UI boundary is the minimal boot/bridge that loads the Blood `wasm32` module
  and binds DOM events.
- Phase 0 proof: a Blood `wasm32` module instantiated in Node and exported `blood_add(2n, 3n) → 5n`.
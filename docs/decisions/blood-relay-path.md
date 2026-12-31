# Blood conversion: the report relay stays a thin Cloudflare Worker around a Blood `wasm32` core

**Decided:** 2026-12-31, for the Blood conversion ([plan 15](../plans/15-blood-conversion.md)).

The "Report a problem" relay is a 205-line Cloudflare Worker (`relay/report/worker.js`). Cloudflare Workers run
JavaScript/Wasm, so a Blood core can only run there as a Wasm module.

**So:**

- Keep `relay/report/worker.js` as a thin Worker entrypoint that instantiates the Blood `wasm32` module and forwards
  requests; the Worker-specific glue stays minimal and documented.
- The relay logic (request validation, routing, rate/format rules) moves to `blood/relay`, tested against the existing
  `relay/report/worker.test.js` behavior.
- Cloudflare Workers Wasm compatibility (`wasm32` vs `wasm32-wasi`) is verified in Phase 2 before the switch; until
  then `worker.js` remains the working implementation.
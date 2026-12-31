# Blood conversion: Hermes keeps a thin Python plugin loader; plugin logic moves to a Blood `linux-arm64` binary

**Decided:** 2026-12-31, for the Blood conversion ([plan 15](../plans/15-blood-conversion.md)).

Hermes loads its plugin as Python (`__init__.py`, `register(ctx)`, hooks, tools, dashboard routes) inside the proot
Debian on the phone. Hermes does not load a native Blood plugin directly today.

**So:**

- `hermes-plugin/hermes-mobile/__init__.py` stays as a minimal Python loader that registers Hermes hooks, tools, prompt
  sections and `/api/plugins/hermes-mobile/*` routes, and forwards all work to the Blood `plugin-core` binary.
- `plugin-core` is built for `linux-arm64` (`aarch64-unknown-linux-gnu`, Blood's release target for Linux arm64) and
  runs inside the proot Debian alongside Hermes. Forwarding uses a local IPC contract (local socket/HTTP; final
  mechanism recorded when Phase 3 starts) with the existing local-auth rules.
- All plugin logic moves: `plugin_api`, `theme_api`, `local_auth`, `phone_taint`, `phone_app`, `phone_data`,
  `cron_ticker`, `checkpoints`, `canvas`, `chat_search`, `diag`, `bots`, `auto_mode`, `gallery`,
  `google_workspace`, `claude_login`, `library`, `openui*`.
- Verify glibc compatibility of `linux-arm64` binaries in proot Debian during Phase 3; if Hermes gains external
  tool servers or MCP plugin support, shrink the Python shim further.
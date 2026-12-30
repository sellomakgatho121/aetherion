# 15: Full Blood conversion — plan and inventory

Read [README.md](README.md) and the repository [AGENTS.md](../../AGENTS.md) first. This plan is not a chat
feature; it is the program to convert Aetherion's app-owned code to [Blood](https://github.com/anomalyco/blood)
(the language for new tools and components here, pinned to `0.0.28`). Read
[`tools/blood/AGENTS.md`](../../tools/blood/AGENTS.md) for the existing Blood workspace and parity-test pattern.

## Goal

Rewrite Aetherion so that **all app-owned logic and rendering are written in Blood**, with only the thin
platform shims that the operating systems and host frameworks make unavoidable. Feature behavior, security
properties, wire protocols, storage keys, user-visible wording and performance/battery characteristics must
stay the same, verified by the existing checks plus new parity tests.

"Entire app in Blood" means:

- **Blood owns** protocol/auth/state logic, routing and handlers, services' decision logic, data transforms,
  CLI/phone-side logic, relay logic, plugin logic, and web UI logic where Blood can compile (native
  `cdylib`/`exe` via JNI or Wasm for the WebView).
- **Thin, documented shims remain only where required by a host** (each listed in `docs/SPEC.md`):
  1. **Android framework entrypoints** (Java/Kotlin): `Activity`/`Service` lifecycle, `WebView` host,
     `NotificationManager`, permissions, Keystore/biometrics, Shizuku `rish`/`app_process` launches and
     the JNI bridge — Android APIs are Java/Kotlin; Blood supplies the compiled `android-arm64` `cdylib`.
  2. **Hermes plugin loader** (Python): Hermes imports `__init__.py` and calls `register(ctx)`; keep a tiny
     Python loader that forwards hooks/tools/routes to the Blood plugin binary.
  3. **WebView boot** (HTML/CSS/JS): the WebView loads an HTML page; a minimal boot/bridge script loads
     the Blood-compiled `wasm32` module and binds DOM events. React is not kept once the UI is converted.
  4. **Cloudflare Worker loader** (JS): a wrapper that instantiates the Blood `wasm32` relay module.
- **Nothing else**: no app logic left in Python, Java, TypeScript or shell beyond these shims.

## Current baseline (2026-12-31)

- Blood `0.0.28` (pre-alpha, no backward compatibility before 1.0); Android target:
  `--target android-arm64` (`aarch64-unknown-linux-android28`, NDK API 28+, `exe`/`cdylib`/`dylib`, **no
  `staticlib`**); Linux arm64 target `linux-arm64` (`aarch64-unknown-linux-gnu`, release CI) for the proot
  Debian side; `wasm32-unknown` / `wasm32-wasi` for WebView/Worker (the host has `wasm-ld`).
- `tools/blood/` workspace (`members: ["changelog"]`, `toolchain: "0.0.28"`) already ports
  `tools/changelog.py` to `tools/blood/changelog/changelog.blood` with parity tests
  (`tools/test_changelog_parity.py`); `blood check`, `blood lint`, `blood test` pass 12/12 locally.
  CI has a `blood` job (`.github/workflows/ci.yml`) that checks, lints, builds and runs parity tests.
- Dev machine: Blood 0.0.28 + Clang/LLVM + MSVC Build Tools/SDK (Windows native); Android SDK at
  `C:\Android\sdk`, JDK 21, `adb`; **no Android NDK installed yet** (`ANDROID_NDK_HOME` unset).
- Aetherion is an Android app today: a **WebView React 19 + Vite 7 page** (`web/`, ~99k lines), a
  **gradle-less Java Android shell** (`android/`, ~26.5k lines; `android/build.sh` uses `aapt2`, `javac`,
  `d8`, `zipalign`, `apksigner`, `android-36.jar`, min SDK 26, target 35), a **Python Hermes plugin** running
  inside proot Debian (`hermes-plugin/hermes-mobile/`, ~9.5k lines), **Termux/proot phone scripts**
  (`phone/`, ~2k lines), a **Cloudflare Worker relay** (`relay/report/`, ~500 lines) and **tools/tests**
  (`tools/`, ~24k lines incl. Blood workspace).
- In-process/loopback architecture is the contract to preserve: WebView page ↔ `MainActivity` bridge ↔
  `HermesService` event listener (`127.0.0.1:9121`) ↔ plugin `POST /event` × dashboard `127.0.0.1:9119`
  (`/api/*`, `/api/ws`), `cron_ticker` (`127.0.0.1:9122`), `BgHost` (Shizuku, kernel-picked port) and
  `HermesService` setup routes. Full detail: `docs/spec/02-01-processes-and-ports.md`, `02-02`, `02-03`.

## Inventory (measured on branch `feat/blood-tools`)

Line counts are approximate (`Measure-Object -Line` over non-generated sources; includes tests and CSS/docs
where noted). Generated/vendor/tests are called out so ports target real code.

### 1. `web/` — ~98.8k lines, 270 files (React 19.3, Vite 7.3, TypeScript)

- `web/src/components/` — 49 files, ~14.5k lines: `Settings.tsx` 1512, `Setup.tsx` 1240, `Screens.tsx` 1026,
  `Sheets.tsx` 894, `Markdown.tsx` 838, `SessionList.tsx` 710, `Canvas.tsx` 661, `Composer.tsx` 623,
  `Connectors.tsx` 622, `ChatItems.tsx` 523, `Marketplace.tsx` 521, `Providers.tsx` 431, `Rotation.tsx` 347,
  `Bots.tsx` 346, `Media.tsx` 338, `RequestSheet.tsx` 284, `ui.tsx` 287, `Uninstall.tsx` 264,
  `GoogleConnect.tsx` 224, `Report.tsx` 206, `Connect.tsx` 204, `HermesSettings.tsx` 185, `SignIn.tsx` 177,
  `Gallery.tsx` 176, `OpenUIBlock.tsx` 158, `SttSettings.tsx` 129, `Scrubber.tsx` 128, `StatsCard.tsx` 118,
  `VideoEmbed.tsx` 103, `Queued.tsx` 103, plus smaller components.
- `web/src/` root — ~84k lines incl. tests and CSS: many pure-logic `.ts` modules (e.g. `gateway.ts`,
  `bridge.ts`, `secure-bridge.ts`, `canvas.ts`, `queue.ts`, `chatorder.ts`, `chatview.ts`, `commands.ts`,
  `conn.ts`, `connectors.ts`, `localalert.ts`, `models`/`modelcache.ts`, `providers.ts`, `report.ts`,
  `scrub.ts`, `settings-search.ts`, `setupflow.ts`, `stt.ts`, `tasks.ts`, `themes.ts`, `live.ts`,
  `livespeech.ts`, `htmlframe.ts`, `openui-*.ts`, `phone-data-*.ts`, `plugin-sync.ts`, etc.) with colocated
  `*.test.ts` vitest files, plus `styles.css`, `App.tsx` (38 KB), `main.tsx`.
- Dependencies that must be re-evaluated if UI is rewritten: `react`, `react-dom`, `zustand`, `zod`,
  `react-markdown`/`remark-*`/`rehype-*`/`katex`/`mermaid`, `@openuidev/react-*`.
- Existing verification: `cd web && npm test && npm run build`; Playwright browser e2e
  `tools/web-e2e/run.sh` (mock Hermes, `tools/web-e2e/checks/*.cjs`, `mock.cjs` 1534 lines).

### 2. `android/` — 101 files, ~26.5k lines (Java; gradle-less APK)

Biggest classes and likely Blood-target roles (role split matters more than raw size):

- **Activity/WebView/bridge**: `MainActivity.java` 3111 (WebView, JS `@JavascriptInterface` bridge,
  deep links, shortcuts, share, theme/insets, media proxy), `NativeChat.java` 1534, `NativeApi.java` 212,
  `AetherionApp.java` 180, `LiquidComponents.java` 1123, `SkinPalette.java` 163, `GlassLab.java` 146,
  `GlassShader.java` 117, `HermesSkin.java` 115 (Android views/glass UI).
- **Service/events/notifications**: `HermesService.java` 2316, `EventsListener.java` 203, `AnswerBox.java` 187,
  `Gateway.java` 261, `LocalServer.java` 399, `LocalClient.java` 788 (local HTTP/line protocols).
- **Auth/crypto/protocol**: `LocalKey.java` 698, `LocalAuth.java` 239, `RemoteGuard.java` 168,
  `ApprovalLock.java` 193.
- **Shizuku/background/autostart**: `BgHost.java` 1082 (runs as shell uid via `rish app_process`, local HTTP
  server), `ShizukuKeeper.java` 567, `KeeperPlan.java` 178, `AdbPairing.java` 464.
- **Voice/STT/TTS**: `LocalStt.java` 833, `Voice.java` 774, `SttEngine.java` 330, `SttModels.java` 255,
  `TtsMedia.java` 112, `Ambient.java` 216.
- **Data/sync/setup/diagnostics**: `LocalDashboard.java` 525, `PluginSync.java` 308, `SetupLines.java` 248,
  `PhoneDataChats.java` 236, `PhoneDataGrants.java` 191, `PhoneDataRoute.java` 178, `PhoneDataWording.java` 137,
  `PhoneData.java` 128, `DiagLog.java` 201, `DevTools.java` 144, `Uninstall.java` 208.
- Build: `android/build.sh` + `AndroidManifest.xml` (components/permissions in SPEC 4.2); Java checks:
  `tools/java-check.sh`, `tools/api-check.sh` (API >26 guard rule), `tools/java-websocket.sh`.

### 3. `hermes-plugin/hermes-mobile/` — 24 files, ~9.5k lines (Python inside Hermes in proot Debian)

`dashboard/plugin_api.py` 1342, `phone_taint.py` 1191, `__init__.py` 1108, `local_auth.py` 785,
`phone_app.py` 713, `phone_data.py` 445, `dashboard/theme_api.py` 441, `cron_ticker.py` 374,
`checkpoints.py` 353, `canvas.py` 349, `chat_search.py` 316, `diag.py` 309, `bots.py` 234, `auto_mode.py` 229,
`google_workspace.py` 185, `gallery.py` 136, `claude_login.py` 99, `library.py` 92, `openui.py` 88,
`openui_query.py` 55; `plugin.yaml`, `dashboard/manifest.json`, built `dashboard/dist/index.js`; skills under
`hermes-mobile/skills/`. Spec: `docs/spec/05-*` (12 hooks, 5 tools, 5 prompt sections, 59 dashboard routes on
44 paths). Tests: `tools/test_phone_taint.py`, `test_phone_app.py`, `test_phone_data.py`,
`test_local_auth.py`, `test_theme_api.py`, `test_cron_ticker.py`, `test_token_guard.py`, `test_diag.py`,
`test_chip.py`, etc.

### 4. `phone/` — 12 scripts, ~2k lines (Termux + proot Debian shell/Python)

`hm-local` 676, `plugin-update.sh` 564, `hermes_memory_sync.py` 429, `bootstrap.sh` 308, `uninstall.sh` 235,
`hermes-services` 203 (supervisor loops), `install.sh` 191, `hm-shizuku` 152, `phone-access.sh` 114,
`keep_note.py` 92, `hermes-debian` 84, `hermes-patches.sh` 44. Spec: `docs/spec/06-*`.

### 5. `relay/report/` — ~500 lines (Cloudflare Worker, JavaScript)

`worker.js` 205, `worker.test.js` 192, `README.md` 93, `wrangler.toml`, `package.json`. Handles the
"Report a problem" relay.

### 6. `tools/` — 173 files, ~24.4k lines (test harnesses, dev tools, Blood workspace)

- Blood already: `tools/blood/` workspace with `changelog` member (`changelog.blood` ~19.6k bytes + tests
  ~11k bytes; parity test `tools/test_changelog_parity.py`; CI `blood` job).
- Largest remaining non-Blood tools: `web-e2e/mock.cjs` 1534, `test_local_key.sh` 963,
  `web-e2e/checks/29-phone-data.cjs` 880, `test_local_dashboard.sh` 776, `test_local_auth.py` 740,
  `test_phone_taint.py` 720, `test_local_auth.sh` 697, `web-e2e/checks/12-app-shell.cjs` 688,
  `test_hm_local.sh` 583, `test_plugin_update.sh` 582, `hermes-contract/contract.cjs` 577,
  `test_events_listener.sh` 573, `test_phone_data.py` 549, `test_phone_app.py` 504, `test_theme_api.py` 430,
  `test_cron_ticker.py` 398, `test_token_guard.py` 363, `test_local_clients.py` 339,
  `test_local_switch.py` 337, `battery/bench.py` 289, `e2e.py` 232, `test_changelog_parity.py` 228, etc.
- Repo-wide check entry: `tools/check.sh` (`blood` group runs `blood check`, `blood lint`, native tests,
  `test_changelog_parity.py`). Spec enforcement: `python3 tools/check_spec.py`.

### 7. `docs/` — 204 files, ~12k lines

`docs/SPEC.md` + 40+ `docs/spec/*.md` files (every screen/class/bridge method/route/script is named here;
`check_spec.py` fails when code has a name the spec doesn't mention). `docs/status/`, `docs/plans/`,
`docs/decisions/`, `changes/` conventions apply to every change.

## Target layout

Keep developer CLI ports in `tools/blood/` (existing CI job, parity pattern). Add **`blood/`** as a
repo-root workspace for app runtime code, pinned to the same `0.0.28` toolchain:

```
blood/
  workspace.blood          toolchain "0.0.28"; members: core, web-core, plugin-core, android-core, relay, tools
  core/                    shared: wire/JSON types, HTTP/line framing, MAC/nonce auth primitives, errors, state machines
  tools/                   CLI ports (from tools/, phone/ and relay/ scripts) — or keep in tools/blood/ and move here
  relay/                   report relay core (wasm32 for Cloudflare Worker, native for tests)
  plugin-core/             Hermes plugin logic -> linux-arm64 binary (proot Debian); hooks/tools/routes
  web-core/                pure web logic -> wasm32 module for the WebView page
  android-core/            Android shell logic -> android-arm64 cdylib loaded over JNI
```

Open technical question for Phase 0: confirm how Blood workspaces share local packages (path/import rules
in 0.0.28) before splitting `core`; until confirmed, keep `core` as a member module or duplicate minimal types.

**Platform boundaries (fixed decisions, to be documented in `docs/SPEC.md`):**

- **Android**: keep a Java/Kotlin shell for framework surfaces only; all decision logic moves to
  `android-core` (`--target android-arm64`, `cdylib`; no `staticlib`). Requires the Android NDK (API 28+):
  install via `sdkmanager`, set `ANDROID_NDK_HOME`/`ANDROID_HOME` or `BLOOD_CC`. JNI glue is part of the
  shim; Java API >26 guard rule (`tools/api-check.sh`) stays.
- **Hermes plugin**: Hermes loads a Python plugin (`register(ctx)`, hooks, tools, dashboard routes). Keep a
  tiny Python loader that forwards to the Blood `plugin-core` binary (`linux-arm64` in proot Debian, or a
  local socket/HTTP protocol); move `plugin_api`, auth, taint, phone app/data, canvas, checkpoints, search,
  cron ticker, diag, bots, auto mode, gallery, etc. into Blood. Verify glibc compatibility in proot Debian
  (a `linux-arm64` spike). If Hermes adds external tool servers/MCP, shrink the shim further.
- **Phone side**: `hm-local`, `plugin-update`, `hermes_memory_sync`, `keep_note` become Blood `linux-arm64`
  binaries; keep only minimal Termux entrypoint scripts for Termux-only hooks (`RUN_COMMAND`, `boot`,
  `am broadcast`, PATH setup) and as launchers for the Blood binaries.
- **WebView UI**: Blood compiles to `wasm32`; DOM access needs a minimal JS boot/bridge (no React once
  converted). Two candidate paths for the UI itself: (A) Blood-compiled logic module + thin JS/DOM layer
  generated or hand-written (closest to today's WebView shell), or (B) rewrite the UI in Blood with the
  `ui.web` package or **Bone Native** (independent, early Android UI framework; emulator-only as of late
  2026). Decide after a Phase 0/1 spike; until then keep the React shell as the reference implementation
  and port pure logic to `web-core` with tests.
- **Relay**: keep `relay/report/worker.js` as a thin Cloudflare entrypoint that instantiates the Blood
  `wasm32` module; verify Workers Wasm compatibility before committing.

## Phased roadmap

Each phase is one or more PRs; every PR keeps the repo checks green and updates `docs/SPEC.md` for the names
it adds/changes (plus a `changes/` file if users notice), per `AGENTS.md`. Do not mix two phases in one PR.
All phases except docs-only changes need the Blood finish gate on touched packages:
`blood check`, `blood lint`, `blood test` (native engine where host layers are used), `blood build` for
binaries, plus the area's existing checks.

### Phase 0 — Baseline, NDK, spikes (S; no product behavior change)

- Confirm branch base (`feat/blood-tools` vs `main`/latest app commits) and create workstream status
  `docs/status/blood-conversion.md` (done with this plan).
- Install Android NDK (API 28+); verify a hello-world Blood `cdylib` for `--target android-arm64` and a
  `wasm32` module using `wasm-ld`.
- Spike: (a) Blood `linux-arm64` binary execution contract in proot Debian; (b) JNI call from the existing
  Java shell into a Blood `cdylib`; (c) WebView loading a Blood `wasm32` module; (d) Blood workspace local
  package sharing (see above).
- Record decisions in `docs/decisions/` (one file per decision: Android shim boundary, Hermes shim boundary,
  WebView UI path, relay path); run `tools/check.sh blood` and the `blood` CI job.
- **Acceptance**: baseline checks green; NDK installed; each spike has a repeatable command/result recorded
  in `docs/status/blood-conversion.md`; no product code changed.

### Phase 1 — Port remaining developer tools and standalone CLIs (M, repeatable pattern)

Use `tools/blood/changelog` + `tools/test_changelog_parity.py` as the template. Candidate order (small and
test-covered first): `phone/keep_note.py` (92), `tools/devtoken.py`, `tools/check_spec.py` (define exact
behavior/tests first; it gates CI), `hermes-plugin/hermes-mobile/openui*.py` helpers, `tools/hermes-contract/`
contract (`contract.cjs` 577), then medium tools (`tools/e2e_review_replay.py`, `tools/check-attribution.sh`,
`tools/setup-phone.sh`/`.ps1`, `tools/cleanup`/fixture tools) and `phone/hermes_memory_sync.py` (429),
`phone/install.sh`/`bootstrap.sh`/`uninstall.sh`/`phone-access.sh`/`hermes-patches.sh`. Keep Playwright
browser harness (`web-e2e/`) in JS until Phase 5.
- For each port: `blood check`, `blood lint`, parity test vs original (exit code, stdout, stderr, files),
  parity test added to `tools/check.sh blood`/CI. Delete the original only when parity is green and no
  external caller depends on it (or keep a thin wrapper during transition).
- **Acceptance**: all tools listed as ported have parity tests in CI; `tools/check.sh blood` passes;
  `python3 tools/check_spec.py` passes (spec updated for any renamed/added files/names).

### Phase 2 — Relay and phone-side services (M)

- Port `relay/report/worker.js` core to Blood (`relay` member, wasm32/Worker spike from Phase 0) keeping the
  HTTP contract and `worker.test.js` behavior; keep thin Worker loader if needed.
- Port `phone/hm-local` (676), `phone/plugin-update.sh` (564), `phone/hermes_memory_sync.py` (429),
  `phone/keep_note.py` (if not done in Phase 1) to Blood `linux-arm64` binaries; keep thin Termux launcher
  shims. Add parity tests mirroring `tools/test_hm_local.sh`, `test_plugin_update.sh`, and memory-sync tests;
  run in CI where possible (linux-x64 native build/tests; cross-compile `linux-arm64`).
- **Acceptance**: parity tests green; CI builds `linux-arm64`; device/emulator smoke documented (real phone
  required for final phone-side sign-off).

### Phase 3 — Hermes plugin core (L)

- Port in dependency order: `local_auth.py` (785) → `phone_taint.py` (1191) → `phone_app.py` (713) →
  `phone_data.py` (445) → `dashboard/plugin_api.py` (1342) + `dashboard/theme_api.py` (441) →
  `cron_ticker.py` (374) → `checkpoints.py` (353) → `canvas.py` (349) → `chat_search.py` (316) →
  `diag.py` (309) → `bots.py` (234) → `auto_mode.py` (229) → `gallery.py`/`google_workspace.py`/
  `claude_login.py`/`library.py`/`openui*.py`.
- Build `plugin-core` for `linux-arm64`; Python `__init__.py` becomes a loader/shim forwarding hooks,
  tools, prompt sections and `/api/plugins/hermes-mobile/*` routes (59 routes on 44 paths, SPEC 5.4) to it.
- **Acceptance**: existing Python test suites (taint, phone app/data, local auth, theme API, cron ticker,
  token guard, diag, chip, plugins) pass against the Blood implementation; hook/tool/route parity documented;
  `tools/check.sh`/CI plugin group green; real phone verification for Hermes runtime.

### Phase 4 — Android shell logic → Blood `cdylib` (XL)

- Port logic in dependency order: `LocalKey`/`LocalAuth` (MAC/nonce/key protocol) → `LocalServer`/
  `LocalClient` (HTTP + line protocols) → `Gateway`/`EventsListener`/`HermesService` state/decision logic
  (keep Android Service/notification APIs in Java) → `PhoneData*` → `KeeperPlan`/`PluginSync`/`DiagLog`/
  `RemoteGuard`/`ApprovalLock` logic → `SetupLines`/`LocalDashboard` helpers. Keep Android-specific APIs in
  the Java shim: `MainActivity` WebView/bridge host, notifications, permissions, Keystore/biometrics,
  `WebView`, `MediaRecorder`/TTS/STT engine bindings, Shizuku/`rish`/`am` invocations, `BgHost` process
  entry (the HTTP server logic itself can move to Blood via JNI).
- Add JNI bridge layer; update `android/build.sh` to package the Blood `android-arm64` `cdylib` into the
  APK (and build it when NDK is available).
- **Acceptance**: `android/build.sh` produces an APK; `tools/java-check.sh` and `tools/api-check.sh` pass;
  local Java/endpoint parity tests (`test_local_key.sh`, `test_local_server.sh`, `test_events_listener.sh`,
  `test_local_auth.sh`, etc.) pass or are replaced by Blood parity tests; emulator install + bridge smoke;
  real phone verification for Android surfaces.

### Phase 5 — Web UI (XL, highest risk)

- 5A: Port pure logic modules (`web/src/*.ts` without DOM) to `web-core` (Blood → `wasm32`), with thin JS
  module bridge and vitest parity; target order: protocol/gateway/secure-bridge/queue/state/order/model cache/
  scrub/scrub helpers, then feature logic. Keep the React UI calling the Wasm core; `npm test` +
  `tools/web-e2e/run.sh` stay green after each module.
- 5B: UI conversion spike: evaluate `ui.web` vs **Bone Native** vs generated Blood-wasm DOM layer on real
  device + emulator; write decision in `docs/decisions/`. Then port screens in SPEC 3 order (navigation →
  chat/messages/composer/sheets → settings → setup/sign-in/providers → hub/skills/memory/cron/files/
  projects → bots/marketplace/gallery/report/canvas), deleting React dependencies as screens move.
- **Acceptance**: every screen in SPEC section 3 implemented by Blood; `tools/web-e2e` parity checks pass
  (or Blood e2e equivalents); `npm run build` no longer needed except for thin boot assets; real phone check.

### Phase 6 — Cutover and cleanup (M)

- Delete replaced Python/Java/JS logic; keep only documented shims and list them in `docs/SPEC.md`
  (processes/ports, Android shell, plugin, phone side, web core).
- Remove dead dependencies (`zod`, `zustand`, `react-markdown` stack etc.) once unused; update `AGENTS.md`
  and `tools/blood/AGENTS.md`; add CI coverage for all Blood workspaces (`check`, `lint`, native tests,
  parity tests, android/wasm builds).
- **Acceptance**: release APK built from the converted tree passes `tools/check.sh --all`, CI, battery/perf
  checks (`tools/battery/bench.py` baseline comparison), and a real-phone manual test pass; docs/SPEC fully
  current.

## Verification summary

- Blood gate on every touched package: `blood check`, `blood lint`, `blood test` (`--engine vm` only where
  host layers are not needed), `blood build <entry> -o <out>` for binaries/cdylibs/wasm; `blood-scanner scan`
  optional for security review.
- Repo gates: `tools/check.sh <groups>` / `tools/check.sh --all`, `python3 tools/check_spec.py`,
  `python3 tools/changelog.py check`, `tools/java-check.sh`, `tools/api-check.sh`, `cd web && npm test &&
  npm run build`, `tools/web-e2e/run.sh`.
- Parity discipline: every port keeps behavior identical (exit codes, stdout/stderr, files, wire formats,
  localStorage keys, routes, hook outputs, notification channels) and proves it with a test against the
  original until the original is deleted.
- Real phone checks are flagged per phase in `docs/status/blood-conversion.md`; nothing touching Android/
  Hermes/phone/UI is "done" without the emulator smoke plus a real-phone note in `docs/improvements.md` or
  the relevant status file.

## Risks and mitigations

- **Blood 0.0.28 is pre-alpha** (breaking changes, ownership-checker gaps, unaudited `std.crypto`/TLS):
  pin `0.0.28` in every workspace; keep parity tests; avoid production secrets in unaudited crypto; expect
  rewrites on upgrades (`blood rewrite` on Linux/macOS, manual on Windows); isolate Blood behind shims so a
  compiler regression does not brick the app.
- **Android target limits**: `android-arm64` only `cdylib`/`exe`/`dylib` (no `staticlib`); NDK required;
  Blood cannot call Android framework APIs directly → JNI glue + Java shell is unavoidable. Keep the Java
  shim minimal and audited (`tools/api-check.sh`).
- **Hermes plugin API is Python**: a Python loader stays; keep it tiny and forward to Blood; watch proot
  Debian glibc compatibility for `linux-arm64`.
- **WebView/DOM**: Blood→Wasm cannot draw DOM without a JS layer; full UI rewrite is the largest risk.
  Do the logic-first split (5A) and prove the UI path (5B) with a spike before committing; keep React as
  fallback until parity.
- **Performance/battery**: Blood is fast, but JNI/Wasm boundary calls and extra processes can change battery
  behavior; benchmark with `tools/battery/bench.py` and SPEC 2.5 wake constraints; no unbounded loops.
- **Security**: auth (LocalKey/LocalAuth MAC/nonce), phone-data taint, localhost binding, approval locks
  must move byte-for-byte in behavior; keep existing security tests and add parity vectors; use the Blood
  scanner for new code.
- **Scope/parallel agents**: one phase per PR, one file per shared item, status file updated; do not port
  while a feature is in flight on the same area without rebasing.

## Done means (whole program)

- All app-owned logic and UI are Blood; only the four documented shims remain, each small and specified.
- Every phase's acceptance criteria met; `tools/check.sh --all`, CI, `check_spec.py`, Java/API checks,
  browser e2e, Blood scanner and real-phone manual tests pass.
- `docs/SPEC.md` reflects the converted architecture (processes/ports, Android shell, plugin, phone scripts,
  core web files) and `docs/status/blood-conversion.md` is deleted on completion (per status convention).

## Open questions (resolve in Phase 0, record in `docs/decisions/`)

1. Branch integration: land Phase 0+1 on `feat/blood-tools` or rebase onto latest `main`/current feature
   branch first? (The working copy is based on `7e37048`; `aetherion` has newer commits on another branch.)
2. Blood workspace local package sharing syntax in 0.0.28 (single workspace vs path deps) for `blood/core`.
3. Hermes plugin forwarding mechanism: local socket/HTTP vs direct embedded Blood process; how `register(ctx)`
   hooks/tools are proxied with minimal Python.
4. WebView UI path: `ui.web` vs Bone Native vs generated DOM layer; NDK/JNI packaging in the gradle-less
   `android/build.sh`.
5. Relay: Blood `wasm32` compatibility with Cloudflare Workers (or keep Worker glue).
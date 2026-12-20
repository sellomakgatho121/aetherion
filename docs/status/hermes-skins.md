# Hermes themes: a skin catalogue in Settings → Appearance

Settings → Appearance has a new Hermes themes section that browses the Hermes CLI skin catalogue and applies a skin
to the app. A skin is a set of Hermes colour tokens, laid over the local theme as CSS variables; it changes nothing
about how the app works, and the app never executes a skin's custom CSS or plugin code.

**State** (2026-12-12): implemented on branch `feature/hermux-theme-catalog`. The app's own design is now neutral
(`docs/status/neutral-glass.md`), so a linked skin is the only source of colour on every page, not only chat.

- Web: the catalogue `web/src/hermes-skins-catalog.json` (101 skins from `bchop-studio/hermes-skins-pack` at
  `e559b8d3082857a6e6788a8302812166629c2eef`, MIT), the token-to-CSS mapping, the `hm.hermesSkin` key and the linked
  skin's apply/clear in `web/src/themes.ts` (hex-only colours, runtime skin cache, Android background restore), and in
  `web/src/components/Settings.tsx` the section (Active skin / No skin linked / Clear skin) plus the "Browse N themes"
  sheet with Hermes's built-in skins, install, apply and search. List/install and `config.set` all use the selected
  profile; profile switches re-read that profile's own skin.
- Plugin: `hermes-plugin/hermes-mobile/dashboard/theme_api.py`, included by `plugin_api.py` on the same router, with
  `GET /themes` (built-ins from Hermes's skin engine plus the profile's own skins, per-profile `active`, bounded file
  count/size) and `POST /themes/install` (one skin from the pinned pack, allowed keys and hex colours only, no
  redirects, symlink-safe atomic temp file, written into the profile's `skins/`).
- Tests: `web/src/themes.test.ts` (18), `web/src/liquid-glass.test.ts`, `tools/test_theme_api.py`.

**Verified**

- `python3 tools/test_theme_api.py`: all passed (mocked Hermes/pack; includes redirect refusal, planted temp symlink,
  oversized and non-string-key skin files).
- `vitest run src/themes.test.ts`: 18 passed; full `vitest run`: 776 passed, 6 skipped, 1 pre-existing failure in
  `src/openui-entry.test.tsx` (happy-dom hook timeout, unrelated to this change).
- `node node_modules/typescript/bin/tsc --noEmit` in `web/`: no errors.
- `python3 -m py_compile` on both plugin files and the backend test: OK.
- `python3 tools/check_spec.py` and `python3 tools/changelog.py check`: pass.
- Independent read-only review/security audit: no caller-controlled path/SSRF/code execution found; its findings on
  colour validation, profile scoping, stale colours, native background restore, busy/error handling and backend
  hardening were addressed above.
- Real-Hermes smoke in the venv (`hermes_yaml`'s ruamel reader + the real `skin_engine`): the shipped `dracula` skin
  validates and merges to 43 colours; `customCSS`, a non-hex colour and a non-string key are all refused with 400.
- Web build: `NODE_OPTIONS=--max-old-space-size=3072 node node_modules/vite/bin/vite.js build` succeeds (the default
  Node heap OOMs on this phone). Local-signed APK built with `android/build.sh` (0.9.10/9010) and installed on
  `emulator-5554` with `adb install -r`.
- On that device, Settings → Appearance shows "Hermes themes / No skin linked"; the sheet opens as "Browse N themes"
  with swatches, names, descriptions and Install/Apply states, and the catalogue still renders when the dashboard route
  is missing. Device lock taken and released around the install/taps.
- The two changed plugin files were copied into `~/.hermes/plugins/hermes-mobile/dashboard/` (originals backed up under
  `~/tmp/opencode/hermux-plugin-backup-20261212/`) and the dashboard restarted; `GET /themes` then answered with 10 skins
  and `active`. In the app, installing and applying `dracula`, then `alabaster`, changed the row state to "Applied",
  wrote `~/.hermes/skins/<id>.yaml`, set `display.skin` in `~/.hermes/config.yaml`, and visibly repainted the sheets,
  text and accents. Clear skin returned the row to "No skin linked"/"Apply" and set `display.skin` back to `default`.
- A cold start initially kept the old colours: Hermes sends empty `light_colors`/`dark_colors` for skins without
  variants, and `effectiveColors` treated those empty blocks as the palette. It now merges a non-empty variant over
  `colors`; after reinstalling, a cold start showed the alabaster skin already applied (light surfaces, dark text,
  blue accents) without touching the sheet. `web/src/themes.test.ts`: 20 passed; full Vitest: 778 passed / 6 skipped /
  1 pre-existing `openui-entry.test.tsx` failure.
- After the checks the phone was restored: Clear skin set `display.skin` back to `default`, the `skin:` line was removed
  from `~/.hermes/config.yaml`, the two test skin files were deleted, the dashboard was restarted (`active=default`,
  9 built-in skins, no user skins), and the device lock was released. The new plugin files stay installed so the routes
  keep working; the originals are in `~/tmp/opencode/hermux-plugin-backup-20261212/`.
- Bug-fix loop (2026-12-12): install→apply failure now reports "Installed, but could not apply" instead of claiming
  success; all rows and Clear skin are disabled while an operation is pending; YAML alias/entry/string/depth bounds and
  an overall fetch deadline were added; Android `setBackground` now ignores null/empty and any bad colour without
  throwing. Verified with `python3 tools/test_theme_api.py` (all passed, including 4 new bound tests), 20 theme tests,
  full Vitest (778 passed; one pre-existing `openui-entry.test.tsx` failure), `java-check` (OK; its keeper sub-test only
  failed on Termux's missing `/bin/bash` and passes when run with `bash`), `api-check` (SKIP: no lint in the local SDK),
  and a fresh signed APK build.
- Second audit round (2026-12-12): seven more findings fixed and verified — symlinked `skins/` directory and FIFO
  config/skin files fail closed; nested map keys must be strings; read timeouts answer 504; `light_colors`/
  `dark_colors` survive listing and install; the install response carries the skin name; and Clear skin shares one
  mutual-exclusion lock with Apply/Install. Backend tests grew to cover all seven (FIFO, symlinked directory, nested
  keys, timeout, palette propagation, returned name) and pass; 20 theme tests and typecheck pass.
- Third audit round (2026-12-12): five more findings fixed — symlink rejection before `mkdir` plus writes pinned to an
  open directory fd (`O_NOFOLLOW`, random temp name, `os.replace(..., dir_fd=...)`); non-regular files filtered before
  the listing-slot cap; bounded reads of config and skin files; a single shared operation lock for Apply/Install/Clear
  across sheet and page, with `Done` guarded while busy; and open-phase timeouts mapped to 504. Backend tests cover
  each case (dangling symlink, 200 FIFOs, oversized config, open timeout) and pass; 21 theme tests and typecheck pass.
- Fourth audit round (2026-12-12): five more findings fixed — `Done` disabled while an operation is pending; byte-
  bounded reads (a multi-byte file cannot pass a character-count cap) with `O_NONBLOCK` open and `fstat` before
  switching back to blocking; temporary install files no longer end in `.yaml`; and a hard per-chunk fetch deadline
  using `read1` plus the socket's remaining time. New tests cover the multibyte config, a direct FIFO read and the
  absence of temp skins; backend tests and 21 theme tests pass.
- Fifth audit round (2026-12-12): the two remaining races fixed — `GET /themes` pins the directory with an fd for both
  the scan and every file read, so a swapped-in symlink cannot redirect it, and the pack fetch runs under a hard
  `thread.join(_TIMEOUT)` wall-clock cap in addition to the per-chunk deadline. New tests cover the slow fetch; backend
  tests, 21 theme tests and typecheck pass.
- Final audit round (2026-12-12): the last bug — Clear skin on the Appearance page changed localStorage and CSS but
  did not re-render the section, so it still showed "Active skin" — is fixed with a local render tick in
  `AppearancePage`. Backend/frontend tests, typecheck, spec/changelog and the APK build were re-run green.
- Not committed: this checkout also carries other workstreams' uncommitted changes in shared files (`styles.css`,
  `Settings.tsx`, `theme.ts`, `docs/SPEC.md`), so a commit here would mix them with this feature.

**Verified by this session (2026-12-13)**

- The gateway really sends the canonical skin to the app: a websocket probe on the app's own
  `ws://127.0.0.1:9119/api/ws` received `gateway.ready` with a full resolved skin (9 built-in
  skins + 13 installed pack skins = 22 in the engine; 101 in the bundled catalogue), and a
  `config.set display.skin` write produced a `skin.changed` event on that socket carrying the new
  skin's name and colours. The event lands about 25 s after the write (the gateway's skin watcher
  polls), not instantly.
- A skin really repaints the app: `web/src/skin-repaint.test.ts` loads the REAL `styles.css` in a
  DOM engine, applies the REAL token map, and asserts the COMPUTED values. A dark skin changes
  `--bg`, `--surface`, `--text`, `--border`, `--accent`, `--ok`, `--warn`, `--err` and the whole
  `--lg-*` Liquid Glass layer (`--lg-bg`, `--lg-primary`, `--lg-on-surface`); a light skin does the
  same on a light base; a token the skin does not define keeps the app's own colour; clearing the
  overlay restores every token exactly. 4 passed.
- The skin reaches the app's native chrome through the existing `setBackground` bridge
  (`android/src/com/omarqaterge/hermesmobile/MainActivity.java`), which also persists the colour so
  a cold start paints it before the WebView loads.

**Still not verified**

- No browser e2e check was run for the sheet.
- An install with no network, and a pack response that fails, were exercised only against a mock (the toast path).
- The final neutral APK was seen on the phone only on Settings → Appearance, with no skin linked; chat, the drawer,
  Marketplace and the sheet were not photographed with a skin after the neutral repaint. Agent-VScreen was killed by
  the phone's low-memory killer while the owner's camera app was in front, so the remaining pages were not driven.
- The status/navigation bar colour with a linked skin is covered by storage/bridge tests but was not captured in a
  screenshot next to a skin.

**Next**

- Try the sheet on a phone: install a skin the profile does not have, apply one it does, then Clear skin.
- Add a browser check under `tools/web-e2e/checks/` for the section and the sheet (search, Apply/Install/Applied
  states) if the branch does not ship one.
- Check that a skin applied here is the one the Hermes CLI shows (`display.skin` in the profile's `config.yaml`), and
  that switching profiles brings the other profile's skin.

**Needs a real phone**

- A skin's colours on the page: text, borders, the Liquid Glass surfaces, and that the Android status and navigation
  bar background follows the skin's own background.
- Light and OLED: `light_colors` and `dark_colors` (and `colors` when a skin has neither), plus switching the local
  theme while a skin is linked.
- Clear skin returning the app to the local theme's colours, and the choice surviving a restart.
- An install that fails (offline, or the pack unreachable): the sheet toasts the reason and writes nothing.

**Known limits (from the independent review)**

- Install → apply is not a transaction: if `config.set` fails after the pack file was written, the file stays
  installed; the sheet now says "Installed, but could not apply" and reloads instead of claiming success.
- While one theme operation is pending, every row and Clear skin are disabled, so a late reply cannot overwrite a newer
  choice. `config.set` replies that arrive after a transport failure are still not reconciled with the local state.

**Links**

- Spec 3.15 (Appearance and the theme browser), 5.4 (`GET /themes`, `POST /themes/install`), 5.0 (`theme_api.py`),
  2.4 (`hm.hermesSkin`), 7.2 (`test_theme_api.py`).
- `changes/2026-12-11-hermes-skins.md`.

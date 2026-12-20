# Liquid Glass redesign — rolling backlog (2026-12-20)

## Goal
Every UI surface in Aetherion wears the Liquid Glass material and follows one Appearances pipeline: dark/light/system, Hermux skins/themes, Material You and wallpaper, with no functionality loss.

## Standard (owner, 2026-12-20) — the WebView must match or exceed native
The WebView React app (the interface the owner uses) must meet or beat the native `NativeChat` Liquid Glass design in **both** visual beauty and Liquid-UI functionality. Native is the reference floor, not a separate product: real lens optics (bevel refraction, rim dispersion, specular/rim light, adaptive tint), the `smin` droplet neck, scroll-driven spring top-bar morph, honest Reduce Transparency / Increase Contrast / Reduce Motion, and legible text over a real wallpaper. The WebView may not settle for flat dark cards with blur-as-refraction. Every batch is accepted only if the verifier confirms the WebView is at least at that standard, then looks for where it exceeds it.

## Target correction (2026-12-20, owner)
The **WebView React UI in `MainActivity`** is the interface the owner actually uses (chat, drawer, marketplace, settings, models, appearance — 23 screenshots in `~/Screenshots for you`). All redesign work must land in `web/`. The native `NativeChat` interface is a separate screen the owner does not use; the native batches 1–2 were built on the wrong surface. Web-facing changes from those batches (OpenUI card glass, CSS token sweep) are the only ones that reached the owner's UI. From now on: WebView first; native work only if it serves the WebView shell (transparent WebView over a wallpaper). The Design Verifier runs live on the WebView UI against the owner's screenshots, every cycle.

## The loop (repeat each cycle)
1. **Audit** — re-scan web/ and android/ for surfaces that do not reference glass tokens (`--gl-*`, `GlassSurface`, `liquid-glass`) or `LiquidComponents`; check every prior backlog row's status.
2. **Batch** — take the highest-impact feasible group from the backlog; fix the pipeline before migrating more surfaces onto it.
3. **Verify** — build, install/launch on device where possible, logcat, unit/browser checks; record what could NOT be verified.
4. **Design critique** — a read-only Liquid Glass Design Verifier attacks the batch against the material/optics/motion/legibility/accessibility rules and returns prioritized fixes. Its findings for the next batch are folded into the backlog before commit.
5. **Commit + push** — spec/changelog/status updated in the same commit, with a `Verified:` line.
6. **Re-audit** — back to 1, until the backlog is empty. The verifier runs every cycle, not just once.

## Done
- **Batch 1** (`0dbb8c5`): native chat/glass core — `GlassShader` QWEA0 lens + `sminPoly` droplet neck, `LiquidComponents`, `NativeChat` appearance pipeline + scroll morph, `Ambient` (15 wallpapers), `Appearances` (101 skins), Android 17 build.
- **Batch 2** (`81f8f64`): shared `Palette.java`; AnswerBox glass; MainActivity launch status/nav bars; `LiquidComponents.syncAccessibility` wired from NativeChat/GlassLab; Dynamic UI (OpenUI) cards glass via `openui-glass.css`.
- **Batch 3** (`7f32bc1`): web `--gl-*` skin mapping in `themes.ts` (GL_MAP + tinted glass); legacy-surface CSS sweep (toasts, menus, banners, canvas, hub/setup/gallery, media/TTS/HTML); 44px touch targets; forced-colors block; fullscreen restore via `Palette`; `LiquidDemo` accessibility sync. All native Batch 3 rows closed.

## Backlog (cycle 3 — WebView-first; status from code, impact/effort inferred)

Batch 3 rows are CLOSED (see Done). Cycle 3 re-audit found the target was wrong: the owner's UI is the WebView React app, so the backlog is now WebView-first.

### Batch 3 (CLOSED — kept for record)
| surface | file | status | impact | effort |
|---|---|---|---|---|
| Web `--gl-*` tokens ignore the skin/Monet palette (chat, sheets, cards, OpenUI all follow light/dark only) | `web/src/themes.ts:123-196`, `styles.css:77-105,2838-2857` | OPEN | H | L |
| Toasts, context menus, banners, swipe-bg, devtools strip | `styles.css:195,260,310,1426-1433,1821,2337-2368,2993,4201` | OPEN | H | L |
| Hardcoded mic / callouts / hljs / iframe colours | `styles.css:2618-2619,2642,2885-2893,3007,3122-3129` | OPEN | H | L |
| Canvas panel + chrome | `styles.css:2964-3029` | OPEN | H | L |
| Hub/setup/gallery/bg/welcome cards | `styles.css:3259,3298,3363,3718,3746,3766,3827` | OPEN | M | L |
| Card/set-card/nav-tile faces → glass | `styles.css:4606-4613` | PARTIAL | M | L |
| Reduced-transparency list coverage | `styles.css:4743-4751` | PARTIAL | M | L |
| Native fullscreen restore via Palette | `MainActivity.java:2069` | OPEN | L | L |
| `LiquidDemo` accessibility sync | `LiquidDemo.java:23,53` | OPEN | L | L |

### Batch 4 — WebView Liquid Glass (NEXT — owner's actual UI, live-verifier findings)

From the live verifier against the owner's 23 screenshots (full mandated critique below). The native batches 1–3 rows below are deprioritised behind this.

| finding | file | severity | impact |
|---|---|---|---|
| No wallpaper/backdrop behind WebView; glass has nothing to refract — root cause of flat look | `MainActivity.java:107`, `styles.css:4260-4278`, `theme.ts:12` | critical | H |
| "Refraction" is blur+saturation, not optics; sliders ship at 200% | `styles.css:4292`, `glass-settings.ts:16,19` | critical | H |
| Chromatic dispersion deliberately deleted; no rim spectral split | `styles.css:4297` | critical | H |
| Accent floods every pane/hairline instead of per-pixel backdrop tint | `themes.ts:209-214` | critical | H |
| No droplet neck / scroll-driven top-bar morph in the WebView | `GlassSurface.tsx:38,70`, `main.tsx:17` | critical | H |
| Accent wash flattens floor→face→well→key hierarchy | `styles.css:3264,3307` | major | H |
| One-light-source specular missing (symmetric ring only) | `styles.css:84,87,98` | major | H |
| No composited-contrast measurement for glass text | web (no `overLight` equivalent) | major | H |
| Reduce Transparency fallback is a partial selector list | `styles.css:4780` | major | H |
| Sub-44px targets; dead GlassContainer/union API; emoji in canvas empty state | `styles.css:852,3146,3221`, `GlassSurface.tsx` | minor | M |

**Native parity scorecard (live verifier, owner's 23 screenshots): 0 EXCEEDS · 1 MATCHES (Reduce Motion) · 12 FALL SHORT.** Falling short: lens refraction, rim dispersion, specular/light direction, adaptive backdrop tint, wallpaper+backdrop, droplet neck, scroll morph, spring motion, Reduce Transparency, Increase Contrast, legibility, touch targets. Native is the floor; "flat dark cards with blur-as-refraction" fails the gate.

Verifier top 5: (1) real wallpaper behind WebView + palette into `--gl-*` (unblocks 6 of 12 failing rows — the gating change); (2) displacement instead of blur-as-refraction, restore rim dispersion, ship 100% sliders; (3) stop accent-flooding panes, derive tint from backdrop; (4) port droplet neck + spring top-bar morph + use `unionId`; (5) composited-contrast check, token-level Reduce Transparency, Increase Contrast bridge, 44px targets.

### Batch 4 (old native rows — deprioritised, kept for record) — high impact / medium effort
| surface | file | status | impact | effort |
|---|---|---|---|---|
| Unify glass intensity: 3 stores → 1 + WebView bridge | `glass-settings.ts`, `NativeChat.java:1642`, `GlassLab.java:28,98`, `MainActivity.java:3095` | OPEN | H | M |
| Notification palette via Palette + 11 channels | `HermesService.java:1747,2442`, `AdbPairing.java:226`, `DevTools.java:145`, `TtsMedia.java:76` | OPEN | H | M |
| Specialized web surfaces (lightbox/video/audio/TTS/diagram/HTML) | `styles.css:2197,2273,2942,2952,3082,4066`, `VideoEmbed.tsx`, `Media.tsx`, `TtsPlayer.tsx` | OPEN | H | M |
| Native dialogs/toasts/biometric | `MainActivity.java:2120,2130`, `ApprovalLock.java:149`, `AdbPairing.java:71` | OPEN | H | M |
| Reply-content surfaces (table/code/reasoning/notice/find/slash) | `styles.css:351,680,695,712,1045,1104,1111,2130` | OPEN | M | M |

### Batch 5 — medium/low
Onboarding/first-run cards (`styles.css:3259,3298,3718,3746,3802`); launcher icon + shortcuts (`shortcuts.xml`, `ic_launcher.xml`).

### Batch 6 — high effort
Native pages + Settings P1 (`PROGRESS.md:18`; no `NativePages` class exists yet).

## Design verifier critiques (read-only, attacks the design, every cycle)

Run every cycle. Findings are folded into the backlog; a fix that lands is struck through here with the batch that closed it. The cycle-3 LIVE verifier used the identical mandate and format to cycle 2, with the WebView UI + owner's 23 screenshots as ground truth; its critique is folded into Batch 4 above and its top 5 is listed there.

### Cycle 2 (native target — superseded as primary; kept for record)

**Critical**
- C1 Reduce Transparency never fills opaque: `GlassShader.java:71-72,81` only zeroes refraction/dispersion; the pane still samples the backdrop, tints, dims and scrims (`LiquidComponents.java:451-457`). Decouple from Increase Contrast; add an opaque fast path. → Batch 4.
- C2 Web glass has no optics: every recipe is `background + border + backdrop-filter(saturate,blur) + shadow` (`styles.css:4249-4340`); `--gl-refraction` only scales blur/saturation, so raising it makes the pane milkier, not more transmissive. Real displacement filter needed, or rename the control. → Batch 4.
- C3 Native lens samples a stale, pre-blurred, half-res snapshot: capture debounced 80 ms + 6 px CPU frost before the lens (`NativeChat.java:427-457`, `LiquidComponents.java:127-172`). Biggest cause of the milky look. Use live/RenderEffect backdrop. → Batch 4.
- C4 No real contrast measurement: `overLight()` uses a raw threshold; semantic colors (warn/ok/err/accent) never flip; primary button white on accent ≈3.65:1 (`LiquidComponents.java:325-347,487-490,568-570`). Compute WCAG ratios on the composited pane; test on a light wallpaper. → Batch 4.

**Major**
- M1 Web `--gl-*` ignored the skin → **fixed in Batch 3** (`themes.ts` GL_MAP + tinted glass, 23/23 tests).
- M2 Three glass-intensity stores, same key + incompatible units → Batch 4 (same as backlog batch 4 row).
- M3 200% intensity is a destructive shipped stress-test; cap at 150, keep 1.0 default → Batch 4.
- M4 Ambient ticker runs at hardcoded 16 ms on 120 Hz, invalidating every lens every frame; real dt + throttle → Batch 4.
- M5 Top-bar morph calls setLayoutParams/setTextSize every spring frame → Batch 4.
- M6 Two symmetric specular lobes + light-direction mismatch native vs web → Batch 5.
- M7 Recessed wells cast raised shadows; native never uses `--gl-inset` → Batch 5.
- M8 AnswerBox glass has a flat 1×1 backdrop (edge-lit plastic, not glass), and accent/surfaceTint not restored on destroy → Batch 4.

**Minor (fold into relevant batch)**
m1 segmented/press use bezier fakes vs spring; m2 `GlassSurface` union/container API dead; m3 reduced-transparency list partial + no `forced-colors`; m4 sub-44px touch targets in video/specialized; m5 Palette uses luminance not ratios (covered by C4); m6 debug intents ship in production.

**Genuinely good — do not break:** real native lens optics + dispersion concentrated at rim; real spring integrators for droplet/top-bar with `sminPoly` neck; text composited after shader; one native appearance pipeline; honest API 26–32 software fallback; web motion discipline + M3 curves; coherent floor/face/well/key tokens; OpenUI inline shadow-root decision.

## Batches 1–3 WebView integration audit (cycle 3, read-only) — verdict: NOT end-to-end integrated

Web-facing code from batches 2–3 is byte-identical in the bundle the WebView loads (`assets/www/index.html` = `web/dist/index.html`), and the app launches clean with no JS errors. Batch 1 is native-only by construction. The failure is state integration, not compilation. Gaps:

- **Closed in this cycle:** cold start ignored saved Glass & motion (`main.tsx:33` now calls `applyGlassIntensity(loadGlassIntensity())`); `GL_MAP` missed `--gl-floor-2` (drawer/canvas stayed neutral — now mapped); non-catalogue skins only synced on profile switch (`gateway.ts:225` `afterConnect` now calls `syncProfileSkin()`).
- **Still open — must close before/with Batch 4:** no appearance bridge between WebView and native (`secure-bridge.ts` has only `setBackground`/`isSystemDark`); wallpaper and glass intensity do not cross; `setBackground` (web) vs `Palette.fromPrefs` (native) last-writer-wins on bars/root; `android/build.sh:88` `min-sdk-version 37` conflicts with the documented min Android 8.0; no runtime WebView computed-style checks (OpenUI card, color-mix fallbacks, forced-colors, 44px targets) — a bundle grep is not a visual check.

Acceptance for Batch 4 is the parity gate above, plus these state gaps.

## Fully done — do not re-report
OpenUI card surfaces; AnswerBox; chat topbar/composer/bubbles/tool rows/sheets/drawer; shared `Palette.java`; launch theme + status/nav bars; GlinUI token sets in both themes; global reduced-motion clamp.

## Guardrail
A blind `var(--surface)` → `var(--gl-*)` sweep is wrong: legacy declarations at `styles.css:224,1176,1292,1527,1615,1886,2008,2687,2750` are already superseded by the later GlinUI block. Target only un-overridden selectors. Platform BiometricPrompt/system dialogs cannot carry glass — scope those to colour/theme.

## Verification notes
Playwright does not run on Android; browser e2e cannot run here. Native changes verified by APK build/install/launch/logcat and Agent-VScreen element + screenshot view. CSS changes verified by typecheck, unit tests, production build and rules present in the built bundle; say plainly when a pixel-level check was not possible.

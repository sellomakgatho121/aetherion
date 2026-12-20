# Native liquid-glass redesign — working plan

Updated 2026-12-18. This is an active, multi-session effort. Nothing here claims the app has been ported.

## Goal
Every screen, bar, tab, card, button, sheet and control in Hermux is drawn natively with one AGSL liquid-glass material system: real backdrop refraction with dispersion, a continuous top-lit rim, tactile keys, recessed wells, and transform-only motion at phone frame rates. The WebView/React UI is reference material, not the shipping target.

## Decisions
- Build path **confirmed feasible (2026-12-12)**: a minimal Gradle 8.9 + Kotlin 2.0.21 + AGP 8.7.3 + Compose debug APK builds natively in Termux (`android-compose/`, `android-compose/RESULT.md`, `BUILD SUCCESSFUL in 2m 6s`). The required override is `android.aapt2FromMavenOverride=$PREFIX/bin/aapt2`, because AGP's Maven aapt2 is glibc-linked. Compose is therefore the UI target; the existing javac APK pipeline stays for the current app until parity.
- Renderer: `android.graphics.RuntimeShader` (AGSL, API 33+) sampling a captured backdrop through a `BitmapShader`; labels/icons are composited AFTER the shader so they stay sharp. This follows both Apple's material guidance and GlinUI's `background-clip: padding-box` rule. The app's minSdk is 26, so callers must guard on `LiquidComponents.supported()`.
- Design source: `~/tmp/opencode/lgref/NATIVE-GLASS-SPEC.md` (verified GlinUI numeric tokens + Apple guidance, 2026-12-12) and the reference images in the same folder. No invented constants.
- Where the user wants maximum beauty, performance is not a limiting constraint — but the rendering path still runs on Choreographer with one shader per surface, not per pixel loops on the CPU.
- Intensity controls are real uniforms (refraction, reflection, motion), not decorative sliders.
- First shippable native screen stays in the javac pipeline (Java Views, no Gradle migration): `NativeChat` is an ordinary Activity beside `MainActivity`, with the WebView still shipping until parity. Device loop without root runs through Shizuku (`~/bin/rish -c 'am …'`), because the device lost root on 2026-12-18.

## Current state (evidence, 2026-12-18)
- `android/src/.../GlassShader.java` — shared AGSL lens: edge-driven normal displacement, RGB dispersion, thin rim, single top light, dome highlight, sweep glint, fill and profile uniforms.
- `android/src/.../LiquidComponents.java` — the reusable native component set (`setBackdrop`, `frost`, `setIntensities`, `setAccent`, `bubble`, `surface`, `button`, `card`, `bar`, `segmented`, `slider`, `sheet`) with self-painting `GlassFrame` / `GlassBubble` views, reduced-motion guards and 44dp targets.
- `android/src/.../NativeChat.java` — P0 chat screen. Verified on the Galaxy S25 FE (Android 17, Agent-VScreen display 7): `--es resume 20261212_045458_6da01e` opened the stored session "Hi #8", drew the user bubbles, the assistant turn and three warm glass **TURN FAILED** cards with the HTTP 429 free-limit detail; the composer and Send sit on glass, text stays sharp over the frosted backdrop. `--es open glass` opened the Glass & motion sheet: frosted bottom sheet, serif title, Refraction / Reflection / Motion sliders at 100 % and the Calm · Glassy · Liquid preset button, Done. Captures in `~/tmp/opencode/snap_s.png`.
- `android/src/.../Gateway.java` + `tools/java-websocket.sh` — JSON-RPC WebSocket client for the dashboard gateway (session.list / resume / prompt / events; main-thread callbacks).
- `android/src/.../HermesSkin.java` + `tools/test_hermes_skin.sh` — Hermes skin payload resolved to native colours, same rules as `web/src/themes.ts` (parity test).
- Web: `web/src/glass-settings.ts` (Settings → Appearance → Glass & motion: three sliders 0–200 %, Calm / Glassy / Liquid presets, `hm.glass`, `--gl-*` tokens) with unit tests passing; full web suite 785 passed / 6 skipped at 2026-12-12 (pre-existing `openui-entry.test.tsx` timeout).
- `GlassLab.java` / `LiquidDemo.java` — hidden lab and component smoke-test activities, still ad hoc.
- Live model streaming is not verified end-to-end: the gateway answers free-model turns with `HTTP 429: Free usage limit reached` (`failed_turn`), which is exactly what the glass failed-turn card shows.
- Port inventory: `~/tmp/opencode/PORT-INVENTORY.md` — 12 page types + chat, 10 Settings sub-pages, 8 chat sheets, ~10 overlays, ~20 component families, 92 keyed bridge RPCs.
- The shipping app is still WebView-based; `NativeChat` is a debug-exported activity (`android:exported="true"` so Shizuku uid 2000 can start it) with debug extras (`open`, `say`, `resume`, `refraction`/`reflection`/`motion`, `snap`) that must be gated or removed before release.
- Slider fill colour: checked 2026-12-18 — the lavender fill in the 15:02 capture is the active Hermes skin's accent (`deep-void` `ui_accent: #7060a0`), not a wrong default; with no skin linked the fill is the warm default `226,150,80`.
- Fixed 2026-12-18: the native Glass sheet clamped its sliders to 0–100 %, so the Liquid preset (155/150/125) dropped back to 100 on reload; it now spans 0–200 % like the web controls (`clampPct` and the slider scale).
- Late 2026-12-18: extreme-glass pass landed — `GlassShader` v2 (SDF lens, inward rim refraction, normal-aligned RGB dispersion, vibrancy + adaptive tint, two-lobe specular, touch bulge) and dynamic components (press grow + illuminate, morphing segmented capsule, liquid slider with velocity squash, sheet/card/bubble entrances), verified on the Galaxy S25 FE (chat + Glass sheet captures). Same evening the app was renamed **Aetherion** (brand only: label, copy, docs, `aetherion.apk` with a `hermux.apk` migration alias; wire protocols and the package id keep their `hermux` names). Research for the Aetherion feature roadmap is in flight; selection + plan come after it.
- 2026-12-20: `GlassShader` v3 ported measured recipes from four evaluated OSS Liquid Glass projects (licenses and activity checked; `docs/research/2026-12-20-liquid-glass-resources.md`): superellipse bevel with exact Snell shift (IOR 1.5), wide-epsilon SDF gradient (no pill seam), dispersion 0.03 (was 0.14; measured iOS 0.018–0.030), press luminance lift 0.06 and a −0.17× touch magnifier, ordered dither. Built and rendered on the S25 FE (drawer snapshot, no AGSL errors in logcat).

## Phases
1. [x] **Build path confirmed.** Gradle/Kotlin/Compose builds natively in Termux; see `android-compose/RESULT.md`. The old javac pipeline stays for the shipping app until parity.
2. [x] **Design system (first pass).** `LiquidComponents.java`: surface, button, card, bar, segmented, slider, sheet — rest/pressed, per-component lens profile and fill, 44dp touch targets, reduced-motion guard.
3. **P0 chat.** Header, message cards, composer plus send key, failed turns and Glass & motion sheet are done and device-verified; still to do: drawer and session list, the remaining sheets, approval sheet verified on device, mic key, streamed reply live check once a turn succeeds.
4. **P1 pages and Settings.** Hub, skills, memory, cron, files, projects, marketplace, gallery, bots; Settings hub and 10 sub-pages, including the Glass & motion controls (web controls done; native Appearance page pending).
5. **P2 rich content.** Markdown/code/diff/media/OpenUI — legibility first, glass restrained on content surfaces.
6. **P3 native edges.** AnswerBox, MainActivity dialogs, approval lock, notifications, setup/uninstall.
7. **Retire WebView** only at feature parity; keep the React bundle as a frozen reference until then.

## Success criteria
- Each screen visually passes against the reference images, not just against the previous build: sharp text on glass, one light direction, thin rim, distinct material per component, real shadows and grain.
- All 92 RPCs remain keyed and functional; skins/theme colours still flow through one accent token.
- Sliders visibly change refraction, reflection and motion live, and persist.
- Real-device captures of every ported screen in dark and light; reduced-motion and reduced-transparency paths verified.

## Risks
- Gradle/Kotlin/Compose may not build on this Android/Termux host; the isolated spike decides this before any app code depends on it.
- Feature parity across 92 RPCs is the real cost, not the shader. Do not claim completion screen by screen.
- Live backdrop capture over a scrolling list is expensive; measure frame pacing before locking the rendering path.
- Without root, device installs and launches go through Shizuku (`rish`); `pm install` needs a fresh file name in `/data/local/tmp` every time (root-owned files there cannot be overwritten).

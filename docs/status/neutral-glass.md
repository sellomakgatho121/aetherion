# Neutral universal Liquid Glass design

Settings and chat no longer ship the purple Stitch palette. Dark is `#0b0b0b`, OLED black, Light white; surfaces, borders, accents and glass tints are greys and white/black alpha. A linked Hermes skin is the only source of hue (`web/src/themes.ts` maps its hex tokens onto the root CSS variables). All decorative hue literals in `styles.css` were replaced by tokens or `color-mix(in srgb, var(--lg-*) …)`, including the element-level tint overrides that previously made skins apply only to chat.

The GlinUI material (`--gl-*` and `--key-*` tokens) replaced the single frosted-gradient recipe with four materials: glass panes (one `saturate(180%) blur()` pair and a top-lit ring) for the header, composer, drawer, sheets, pills and the user bubble; lifted faces (`--gl-sheen` over `--gl-face-1`, `--gl-ring` on the border box) for cards, settings cards, theme cards, nav tiles and tool cards; recessed wells (`--gl-well` + `--gl-inset`) for inputs, search, code and diffs; and tactile keys (registered `--key-top`/`--key-bottom` gradients, inset light/shade, `--key-edge`) for buttons, the segmented control's selected option and the slider thumb, with the solid `--key-solid-*` key for Send, Allow and the primary button. Light, OLED and dark set the tokens themselves, so per-component light overrides were deleted. The coloured ambient stage was deleted: the floor is `--gl-floor-1` with the grain overlay and one faint neutral top glow. Opaque `--gl-face-1` fallbacks cover WebViews without `backdrop-filter` and `prefers-reduced-transparency: reduce`.

Motion (transform/opacity only): keys and lit faces press at `scale(0.98) translateY(1px)` in 120 ms and release on the 340 ms spring, 300 ms sheet rise, 360 ms screen entry, 1.25× slider-thumb growth on drag, and scroll-direction card lean driven by one passive listener in `main.tsx` (`data-scroll-dir`, cleared 160 ms after scrolling). Modelled on Gama (press ring, plain page swap) and Goat (capsule-edge card shaping in both scroll directions, slider pill). Reduced motion removes every transform and view-transition animation.

Stitch: new private project `9950320536191559120` “Hermux — Neutral Glass” has five matching screens — chat, Settings → Appearance, chat drawer, Marketplace and the Hermes skins bottom sheet. The original purple screen (`Hermux — Liquid Glass`, project `73744766587316391`) remains as the historical reference. Stitch's edit/variant tools refused writes on the existing project, so the neutral system was authored in the new project and implemented in the app.

Page changes keep the existing 360 ms `.screen` entry instead of `document.startViewTransition`: the reference apps'
screen swaps were observed as plain swaps settling under a second, and wrapping the shared store in a view-transition
would touch every state change for no visible gain.

**Verified (2026-12-12).** `tsc --noEmit` clean; full Vitest 779 passed / 6 skipped with the one pre-existing
`openui-entry.test.tsx` failure; `liquid-glass` + `themes` tests pass; `check_spec.py` and `changelog.py check` pass;
`oc-design-scan` finds no hue literals. Vite build succeeds. A signed APK (0.9.10/9010) built and installed before the
GlinUI material pass, which has not yet been packaged. Headless Chromium captures of the built bundle against
`tools/web-e2e/mock.cjs`: dark chat and drawer on the neutral floor, Settings cards, Appearance theme cards, the
Browse themes sheet, the model sheet, light Appearance and light chat, and `prefers-reduced-transparency: reduce`.
Rings, wells, key faces and the lit top edges render as intended; the two drawer bars, the bottom sheets and the
composer show the one saturate/blur pair. Setting `--accent` to red tints only accent-driven parts (the sent bubble
at 8%, section labels, the Tasks pill) and leaves every pane achromatic. The coloured ambient stage is gone.
A skin's repaint, cold-start persistence and Clear skin were verified earlier with `dracula`/`alabaster`
(`docs/status/hermes-skins.md`).

**Not verified.** The GlinUI material has not been seen on the phone itself (Agent-VScreen is being killed by the low
memory killer and the phone is in use), and it is not in an APK yet. No skin was applied for a screenshot of the new
material: the skins browser's remote catalogue fetch answers 404 under the mock gateway, and its Install button could
not be driven headlessly. The real no-`backdrop-filter` WebView fallback was not seen on a device; the
`prefers-reduced-transparency` path was only emulated in Chromium. The live profile currently has `skin: default`
(no skin).

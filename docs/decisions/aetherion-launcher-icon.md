# The Aetherion launcher icon

**Decided:** 2026-11-03, by the owner, after several rounds of drafts.

Aetherion's launcher icon is a gold caduceus between two thick arrows pointing at the staff (`> <`), on a near-black
background. It replaces the first picture-style icon. The owner chose: gold on dark (not black and white, and not the
reverse), the full caduceus with a smooth helix and small layered wings, and thick chevron arrows (the code-tag
thickness, stroke 9) with their tips toward the staff, at the closest-to-the-staff position that still leaves a gap.

**So:**
- The colours are the app's own: gold `#d9a441` on `icon_bg` `#0E1115` (the same as the app's `bg`).
- The source is `android/icon/aetherion-icon.svg`, drawn by `tools/icon/make-icon.cjs`, which also renders the five
  `ic_launcher_fg.png` sizes. Change the design there and re-render; don't edit the PNGs by hand.
- Keep the whole mark inside the central 66 dp of the 108 dp adaptive icon.
- The caduceus in the icon is drawn for it and is not the ☤ glyph that the empty chat shows (that one comes from the
  phone's system font). The small notification icon (`ic_stat_hermes.xml`) is a separate drawing and was not changed.
- The empty new-chat screen shows the same mark (added 2026-11-03, the owner pointed out it still had the old glyph). The drawer's Aetherion tile still uses the ☤ text glyph; whether to change it is open.

**2026-12-18, the owner's logo replaces the vector source.** The owner supplied a full-bleed winged "A"
(`android/icon/aetherion-logo.jpg`) and asked that the icon fit any launcher shape with no black background in the
corners. `tools/icon/make-icon.cjs` now trims the logo's black porthole ring and corners and uses the inscribed
square of the scene as the adaptive foreground, so circle, squircle and rounded-rect masks are all covered edge to
edge. Accepted trade-off: an opaque full-bleed foreground shows as a solid silhouette on themed (monochrome) icon
launchers. The vector caduceus stays as the empty-chat mark (`aetherion-mark.ts`), as the `--svg` fallback render
path, and the notification icon is unchanged.

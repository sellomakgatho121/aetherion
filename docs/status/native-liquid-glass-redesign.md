# Native Liquid Glass redesign (2026-12-20)

## Goal
Ground-up native Liquid Glass redesign (Apple iOS 26/27 reference) with droplet separation + scroll morph, and a unified Appearances system (mode/skins/themes/wallpapers/Monet) with no functionality loss.

## Done (verified on device, SM-S731B Android 17 / SDK 37, adb localhost:5555)
- Rebuilt `GlassShader.java` as a QWEA0-style AGSL lens (inverse-power bevel refraction, 3-channel dispersion, adaptive tint, two-lobe specular/rim, touch bump, Reduce Transparency/Increase Contrast path) plus two-shape `sminPoly` merge for droplet neck.
- Rebuilt `LiquidComponents.java`: Prismal-style thin slider (4dp track, 26dp glass knob), segmented glass capsule, glass panel/sheet/bubble, adaptive text over light/dark glass, palette scrim for legibility, `DropletBar` (Send pill pinches off composer with liquid neck, spring 0.8/380).
- Rebuilt `NativeChat.java`: unified appearance pipeline (`computePalette`/`applyAppearance`) for dark/light/system + Hermux skins/themes + optional Material You + wallpaper; scroll-driven top-bar morph; Appearances sheet (Mode, wallpaper picker, System colours, 101 skins); skin recolours wallpaper through the same palette.
- Added `Ambient.java` (15 bundled known wallpapers, luminance LUT recoloured to active palette + legibility shade) and `Appearances.java` (bundled `hermes-skins-catalog.json`).
- Build targets Android 17 (`min/target/compile 37`); APK built and installed on device (`com.omarqaterge.hermesmobile`, versionCode 9010).

## Device evidence
- Chat (dark, iOS wallpaper): `~/tmp/opencode/snaps/r2-chat-s.png`, `r4-chat-s.png`
- Droplet separated / neck: `~/tmp/opencode/snaps/r2-drop-s.png`, `r2-neck92-s.png`, crop `~/tmp/opencode/snaps/neck-crop.png`
- Scroll morph (debug): `~/tmp/opencode/snaps/r2-morph-s.png`
- Glass & motion sheet: `~/tmp/opencode/snaps/r2-glass-s.png`
- Appearances: `~/tmp/opencode/snaps/r2-appearance-s.png`, `r6-appearance-s.png` (after removing 2 home-screen wallpapers)
- Light mode appearances: `~/tmp/opencode/snaps/r4-appearance-light-s.png`
- Skin applied (abyssal-plain) + drawer: `~/tmp/opencode/snaps/r3-drawer-skin-s.png`, `r4-drawer-skin-s.png`
- Skin + light mode (derived palette): `~/tmp/opencode/snaps/r5-skin-light-s.png`

## Notes / gaps
- This pass redesigns the native chat/lab/appearance core and shared glass components; other native screens (`NativePages`, Settings, full app surfaces) still need the same appearance/glass pass.
- AGSL requires API 33+ (device is API 37). `RuntimeShader` name collision fixed (`refract` uniform renamed to `refractAmt`).
- Two literal home-screen-icon wallpapers removed per request (`homescreen.webp`, `controlcenter.webp`); 15 wallpapers remain.
- I could not visually inspect screenshots in-model (image input unsupported in this session); verification used on-device capture + logcat/exit-info crash evidence and code review.

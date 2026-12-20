# Liquid-glass resources evaluated — 2026-12-20

Four open-source Liquid Glass projects were checked against the native javac/AGSL pipeline. Metadata read from the
GitHub API on 2026-12-20; licenses confirmed from each repository's license file.

| Project | License | Stars | Last push | Stack | What it offered |
|---|---|---|---|---|---|
| [shayann07/liquidglass](https://github.com/shayann07/liquidglass) | Apache-2.0 | 34 | 2026-12-19 | Kotlin / AGSL | Measured iOS 26/27 parameters (IOR 1.5, dispersion 0.018 regular to 0.030 clear, bevel power, press lift 0.06, touch magnifier −0.17) and a shipped AGSL shader |
| [skydoves/Cloudy](https://github.com/skydoves/Cloudy) | Apache-2.0 | 1307 | 2026-09-13 | Kotlin / AGSL + SKSL | Four-term specular (focal pool, body sheen, Blinn rim glint, back rim), seam-free diagonal gradient, spectral dispersion shift |
| [NEORUAA/Glasmio](https://github.com/NEORUAA/Glasmio) | Apache-2.0 | 297 | 2026-12-19 | Kotlin / Compose | Lens refraction wrapper with SDF, Snell displacement, chromatic functions and outer rays (render infra from AndroidLiquidGlass 2.0.1, Kyant, Apache-2.0) |
| [berkaycatak/adaptive_platform_ui](https://github.com/berkaycatak/adaptive_platform_ui) | MIT | 286 | 2026-12-12 | Dart / Flutter + Swift | Platform-adaptive widgets with an iOS 26 glass capsule |

All four are active and permissively licensed. None can be added as a dependency: three are Compose/Kotlin
libraries and one is Flutter, while Aetherion's native shell is Java Views compiled with `javac` and drawn with
`android.graphics.RuntimeShader` (AGSL). Glasmio's render layer is also an Android library module.

## Ported into `GlassShader` v3

- Superellipse bevel slope and exact Snell refraction shift (liquidglass) replacing the circular rim falloff.
- Dispersion lowered from 0.14 to 0.03 to match the measured 0.018–0.030 range (liquidglass).
- Press feedback: 0.06 luminance lift and a −0.17× touch-local magnification (liquidglass).
- Wide-epsilon SDF gradient to avoid a medial seam on pill shapes; ordered dither against banding.
- Two-lobe directional specular and rim glint kept from v2, aligned with Cloudy's specular recipes.

## Not ported

- Glasmio's outer rays, spectral function set and render infrastructure (Compose-only).
- adaptive_platform_ui widgets (Flutter/Swift; no Views).
- Cloudy's 4-term specular in full (planned for a later shader pass if needed).

Attribution for the ported recipes is recorded in `THIRD_PARTY.md`.

---
rank: normal
---
- **Native screens and dialogs now follow your chosen look.** The answer box and the app's system bars take the colours and dark/light mode of your appearance, including skins and system colours; Increase Contrast makes the glass opaque. Verified: built and installed on an Android 17 phone (Samsung SM-S731B); the native chat launched and rendered the shared palette and glass controls with a clean logcat. The answer box is not externally exported, so it could not be launched directly for a visual check; it is compile-checked.
- **Interactive cards now use the app's glass look.** Tables, charts and forms in replies now sit on the same Liquid Glass surface as the rest of the app, following its light/dark theme, skin and Glass & motion settings. Verified: web typecheck, OpenUI unit tests, production build and the renderer rules checked in the built bundle; the in-browser e2e could not run on Android (Playwright is unsupported here).

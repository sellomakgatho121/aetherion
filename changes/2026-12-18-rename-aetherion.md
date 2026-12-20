---
rank: big
---
- **Hermux is now Aetherion.** The app's name, launcher label, in-app copy, docs and release asset are renamed to Aetherion: the APK ships as `aetherion.apk` (the old `hermux.apk` name is still published beside it so pre-rename installs keep updating), the installers try the new name first, and the launcher and every screen say Aetherion. The wire protocols keep their old `hermux` namespace on purpose — the local-auth hello/token paths, auth headers and storage keys are identifiers, not branding, and renaming them would break installed copies mid-update. The Android package id also stays `com.omarqaterge.hermesmobile` so the update path and signatures are untouched.

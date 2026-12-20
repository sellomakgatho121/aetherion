---
rank: big
---
- **Aetherion reads Aetherion everywhere, and its internal handshakes still work.**
  The WebView bundle inside the APK had been built before the rename, so the app still showed "Hermux" on screen
  325 times; it is rebuilt from the renamed sources and now shows Aetherion. Internal local-auth names are dual:
  peers accept `/aetherion/hello`, `/aetherion/token`, `X-Aetherion-Auth`, `X-Aetherion-Nonce` and
  `X-Aetherion-Proof` alongside the old `/hermux/*` and `X-Hermux-*` spellings, and hello/token answers carry both
  version fields, so an app and a plugin from different releases still pair. This also fixed a real break: the
  app's own server was emitting `aetherion` while its verifier read `hermux`, which could leave "Check setup" and
  slow starts. The MAC domain separator stays `hermux-local-v1` because it is part of the signed proof; the
  Android package id and GitHub repo names stay unchanged for the same reason.

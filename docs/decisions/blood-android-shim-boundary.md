# Blood conversion: Android keeps a thin Java shim; logic moves to a Blood `android-arm64` cdylib

**Decided:** 2026-12-31, for the Blood conversion ([plan 15](../plans/15-blood-conversion.md)).

Blood compiles for Android (`--target android-arm64`, `aarch64-unknown-linux-android28`, NDK API 28+) but cannot call
Android framework APIs directly, and Android targets produce no `staticlib` (only `cdylib`/`exe`/`dylib`).

**So:**

- Java keeps only the framework shim: `MainActivity` (WebView host, JS bridge registration, deep links, shortcuts,
  share, insets/theme), `HermesService` lifecycle and notifications, permissions, Keystore/biometric APIs,
  media/STT/TTS engine bindings, Shizuku/`rish`/`am`/Termux launches, and the `BgHost` process entry.
- All decision logic moves to `blood/android-core` as an `android-arm64` `cdylib` loaded over JNI: `LocalKey` /
  `LocalAuth` (MAC + nonce protocol, key rotation), `LocalServer` / `LocalClient` (HTTP + line protocols),
  `Gateway` / `EventsListener` / `HermesService` state decisions, `PhoneData*`, `KeeperPlan` / `PluginSync` /
  `DiagLog` logic, and the `BgHost` HTTP server logic.
- JNI exports use `@export("Java_<Class>_<method>")` with a matching `ffi: Ffi { symbols: [...] }` in the package
  manifest. Java API >26 guards (`tools/api-check.sh`) and `tools/java-check.sh` still apply to everything that
  stays in Java.
- The Android NDK is now installed (`ANDROID_NDK_HOME` / `ANDROID_HOME` or `BLOOD_CC`); `android/build.sh` will build
  the cdylib and package it in the APK.
- Phase 0 proof: the Android `cdylib` builds as ELF64 AArch64 `SharedObject` with `Java_Spike_add` exported, and the
  same C-ABI/JNI contract works from desktop Java (`add(20, 22) = 42`).
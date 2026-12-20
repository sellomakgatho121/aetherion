# Feasibility result: native Gradle + Kotlin + Jetpack Compose build on Termux

Verdict: **FEASIBLE**. A minimal Compose debug APK builds to completion natively (no proot/chroot/container).

## Exact versions
- JVM: OpenJDK 21.0.13.1 (Termux), `/data/data/com.termux/files/usr/lib/jvm/java-21-openjdk`
- Gradle: 8.9 (`tools/gradle-8.9`, downloaded from services.gradle.org)
- Gradle's bundled Kotlin (build scripts): 1.9.23; project Kotlin plugin: 2.0.21 + `org.jetbrains.kotlin.plugin.compose` 2.0.21
- AGP: 8.7.3; Compose BOM 2024.12.01; activity-compose 1.9.3
- SDK: `/data/data/com.termux/files/home/tmp/opencode/hermux-sdk`, platform android-36 (API 36 / Android 16), build-tools 35.0.0
- Native tools: aapt2 2.20-android-16.0.0_r4, apksigner 0.9, d8 9.2.4-dev — all bionic-linked, execute natively
- Kernel: Linux 6.1.162-android14-11 aarch64

## Build command
```
export JAVA_HOME=/data/data/com.termux/files/usr/lib/jvm/java-21-openjdk
export GRADLE_USER_HOME=<work>/.gradle
export ANDROID_HOME=/data/data/com.termux/files/home/tmp/opencode/hermux-sdk
export ANDROID_SDK_ROOT=$ANDROID_HOME
tools/gradle-8.9/bin/gradle assembleDebug --no-daemon
```

## Result
`BUILD SUCCESSFUL in 2m 6s` — `app/build/outputs/apk/debug/app-debug.apk`, 6.6 MB.
Verified: `apksigner verify` passes (v2), aapt2 badging shows `com.example.glasspoc`, minSdk 24, targetSdk 36, launchable `MainActivity`; APK has 4 dex files containing `androidx/compose/*` classes and the Compose `BasicText` string.

## Blockers hit and fixes (in order)
1. AGP 8.7.3 auto-selected build-tools 34.0.0 (not installed) and tried to auto-install it -> license error.
   Fix: `buildToolsVersion = "35.0.0"` in `app/build.gradle.kts`.
2. AGP warns compileSdk 36 is above its tested 35.
   Fix: `android.suppressUnsupportedCompileSdk=36` in `gradle.properties`. (Alternative: upgrade AGP to 8.9.x with Gradle 8.9.)
3. Gradle alone intermittently failed DNS (`UnknownHostException: dl.google.com`) for 3 jars while curl/Java DNS worked.
   Fix: pre-fetched the 3 jars+POMs with curl into `localrepo/`, added it as first Maven repo in `settings.gradle.kts`; also set `java.net.preferIPv4Stack=true` and `sun.net.inetaddr.ttl=0`.

## Key config that makes it work
- `android.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2` — critical: AGP's Maven aapt2 is glibc-linked and cannot run on bionic; the Termux aapt2 is native. Emits only an "experimental" warning.
- `org.gradle.jvmargs=-Xmx1024m`, `org.gradle.daemon=false`, `org.gradle.workers.max=1` — device has ~1.2 GB free RAM.

## Caveats / not checked
- SDK `zipalign` in build-tools is a stub script that `cp`s input to output (no real alignment). APK installs on modern Android, but it is not byte-aligned.
- Runtime install/launch of the APK was NOT performed (out of scope).
- Only `BasicText` (foundation) was compiled. material3 / graphics-shapes / Android 16 `GlassNode`/liquid-glass APIs were not exercised.
- Initial dependency resolution took ~16 min; subsequent builds ~1-2 min with warm `GRADLE_USER_HOME`.

## Files
`settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `local.properties`, `app/`, `tools/gradle-8.9/`,
`localrepo/`, `build1.log`..`build4.log`, `app/build/outputs/apk/debug/app-debug.apk`.

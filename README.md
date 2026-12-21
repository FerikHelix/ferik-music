# Ferik Music

A lightweight Android music player for old DAPs (Digital Audio Players):
local library browsing, unauthenticated YouTube Music streaming, lyrics,
album coverflow, and best-effort direct USB DAC bypass — in a modern
Material Design 3 (Material You) interface.

- **Platform:** Android 8.0 (API 26) and above, no Google Play services,
  account, ads, or analytics required.
- **Size:** per-ABI release APKs (arm64-v8a, armeabi-v7a), each ≤ 30 MB
  (enforced by `scripts/check-size.sh`).
- **Stack:** Kotlin + Jetpack Compose (Material 3), AndroidX Media3,
  Coil, OkHttp/Ktor, LRCLIB. The YouTube streaming client is the vendored
  InnerTune `innertube` module; USB DAC output uses `libusbdac`.
- **Licence:** GPL-3.0-or-later (see `LICENSE` and `NOTICE` for the
  third-party components this pulls in).

## Build

### Requirements

- JDK 21 (Android Studio's bundled JBR works too)
- Android SDK with platform 37 installed (AGP downloads the 37.1 minor
  platform and build-tools automatically on first build)
- Android Studio (recommended) or command-line Gradle via the wrapper

### Android Studio

1. Open this folder in Android Studio (`File > Open`).
2. Let it sync (it will use the committed Gradle wrapper).
3. Run the `app` configuration, or `Build > Build APK(s)`.

### Command line

```bash
# Point the build at your SDK (one-time):
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
# or: export ANDROID_HOME=$HOME/Android/Sdk

export JAVA_HOME=/path/to/jdk21   # a JDK with javac, 21 recommended

./gradlew :app:assembleDebug     # per-ABI debug APKs in app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest # unit tests
```

### Signed release builds

Create `keystore.properties` in the project root (git-ignored), or export
the equivalent environment variables:

```properties
storeFile=/path/to/release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

```bash
./gradlew :app:assembleRelease   # signed per-ABI APKs in app/build/outputs/apk/release/
bash scripts/check-size.sh       # fails if any APK exceeds 30 MiB
```

## Layout

- `app/` — the Android app (Compose UI, Media3 playback, MediaStore
  library, lyrics, USB DAC output screen)
- `innertube/` — vendored InnerTune innertube client (GPL-3.0, pinned
  commit — see `docs/spike-notes.md`)
- `scripts/check-size.sh` — release size gate

## Notes

- YouTube Music streaming without login is unofficial and best-effort:
  if the upstream service changes, streaming may break while local
  playback keeps working.
- USB DAC bypass is opt-in (Settings → Audio output), device-dependent,
  and falls back to Android's normal audio path when unsupported. The
  audio-output screen always shows the honest active route.
- Lyrics come from embedded tags / sidecar `.lrc` files first, then the
  free LRCLIB API, cached on-device.

# Ferik Music

A small music player for old Android devices, the kind of DAP where a
browser or a big streaming app crawls. It plays your local library, can
search and stream YouTube Music without an account, shows synced lyrics,
and can send audio straight to a USB DAC.

Android 8.0 (API 26) and up. No Google services, no account, no ads, no
analytics. Release APKs are about 3.4 MB per ABI.

<table>
  <tr>
    <td><img src="docs/screenshots/songs.png" width="220" alt="Songs list with A–Z index"></td>
    <td><img src="docs/screenshots/coverflow.png" width="220" alt="Album coverflow"></td>
    <td><img src="docs/screenshots/player.png" width="220" alt="Player with colours taken from the cover"></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/lyrics.png" width="220" alt="Synced lyrics"></td>
    <td><img src="docs/screenshots/dark.png" width="220" alt="Dark theme"></td>
    <td><img src="docs/screenshots/audio-output.png" width="220" alt="Audio output screen"></td>
  </tr>
</table>

## Features

- **Library:** songs, artists, albums and genres read from MediaStore,
  with live updates when files are added or removed. Albums are grouped by
  name and album artist, so compilations and multi-disc albums stay
  together. Cover art falls back to the picture embedded in the file.
- **Browsing:** an A–Z scrubber on every list and an album coverflow.
  Scroll position survives opening a detail screen and going back.
- **Playback:** Media3/ExoPlayer with a media notification, screen-off
  playback, shuffle, repeat (off/all/one), audio focus and headphone-unplug
  handling. Unplayable files are skipped with a message.
- **Player colours:** the player takes its colours from the current cover.
- **YouTube Music:** search songs, albums and artists and play them in the
  same queue as local files. No sign-in. See the notes below.
- **Lyrics:** a `.lrc` file next to the song, then lyrics embedded in the
  tags (ID3 `USLT`, Vorbis `LYRICS`), then [LRCLIB](https://lrclib.net).
  Synced lines highlight and scroll; tapping a line seeks. Online results
  are cached, so they work offline afterwards.
- **USB DAC:** optional direct output to a USB audio device, with
  automatic fallback to Android's normal output. The audio output screen
  always shows which route is actually active.
- **Themes:** system, light or dark.

## Install

Download an APK from the
[Continuous build](../../releases/tag/continuous-build) release. It is
rebuilt on every push to `main`.

- `arm64-v8a`: nearly every phone and DAP from the last several years
- `armeabi-v7a`: older 32-bit devices

Until release signing is configured, those are debug builds (about
29 MB each) signed with a throwaway key, so uninstall the previous build
before installing a newer one.

## Building

Requirements: JDK 21, and the Android SDK with platform 37 (the Android
Gradle plugin downloads the exact build tools on first use).

**Android Studio:** open this folder, let Gradle sync, run the `app`
configuration.

**Command line:**

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # once
export JAVA_HOME=/path/to/jdk21                       # a JDK with javac

./gradlew :app:assembleDebug       # APKs in app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest   # unit tests
```

**Signed release builds:** create `keystore.properties` in the project
root (it is git-ignored), or set the matching `FERIK_KEYSTORE_*` /
`FERIK_KEY_*` environment variables:

```properties
storeFile=/path/to/release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

```bash
./gradlew :app:assembleRelease   # signed per-ABI APKs in app/build/outputs/apk/release/
bash scripts/check-size.sh       # fails if any APK is over 30 MiB
```

The emulator images for x86 are not covered by the per-ABI splits. To run
on one, temporarily add `"x86_64"` to the `include(...)` list in
`app/build.gradle.kts`.

## Project layout

- `app/`: the Android app (Compose UI, Media3 playback, MediaStore library,
  lyrics, USB output)
- `innertube/`: vendored YouTube Music client, pinned commit in
  `docs/spike-notes.md`
- `docs/`: spike notes (pinned versions, findings, measurements), the
  manual hardware checklist, and the screenshots above
- `scripts/check-size.sh`: release size gate

## Notes and limitations

- **YouTube Music streaming is unofficial.** It uses an unauthenticated
  client that can break whenever YouTube changes something. When it does,
  streaming shows an error and local playback is unaffected.
- **USB DAC output is not yet verified on real hardware.** It is built and
  works as far as detection and fallback go on an emulator; testing with an
  iBasso DC04U is pending (`docs/hardware-checklist.md`). Whether a given
  DAC and format take the direct route depends on the device.
- **Float audio output is off below Android 10.** It crashed the stock
  Android 8.0 decoder when skipping tracks.
- Timings so far come from an x86 emulator, not real DAP hardware.
  Cold start to a browsable 5,000-song library is about 1 s there.

## Credits and licence

GPL-3.0-or-later; see `LICENSE`, and `NOTICE` for third-party components.
Built on the InnerTune/InterTune `innertube` client, `libusbdac`,
AndroidX Media3, Jetpack Compose, Coil, OkHttp and Ktor. Lyrics from LRCLIB.

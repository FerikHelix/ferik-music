# Spike Notes — create-music-player-app

## Pinned versions (recorded 2026-12-20, implementation start)

| Component | Pin | Source |
|---|---|---|
| InnerTune-lineage `innertube` module (vendored) | InterTune commit `9608a1ef1418fe2ee030317737f49044d28f46f4` (initially InnerTune `bfba5ec…`, re-pinned — see below) | https://github.com/ItzSkyeYT/InterTune |
| libusbdac (JitPack binary) | `com.github.ostrichbat2k:libusbdac:0.3.0` (commit `2c1adebf8e7baa3760ebbfa6d3d449bfad1b1187`) | https://github.com/ostrichbat2k/libusbdac |
| AGP / Kotlin / Media3 / Compose BOM | 9.5.3 / 2.5.0 / 1.11.0 / 2026.12.00 | Maven (aligned with libusbdac 0.3.0's build) |

## Test hardware (task 1.4) — confirmed 2026-12-21

- DAP: **Snowsky Disc** — not Android, so it cannot run this app. There
  is no Android DAP available for testing.
- USB DAC: **iBasso DC04U** (USB-C dongle DAC).
- Android test host: **not yet named.** Tasks 6.1 (USB spike), 8.1 (API 26
  reference check) and 8.3 (hardware checklist) need a real Android
  device with USB-C to host the DC04U. Record its model and Android
  version here once chosen. Until then the API 26 x86_64 emulator is the
  only reference device, and it has no USB host/DAC support.
- The USB layer stays behind its interface with transparent fallback
  (see design Decision 6).

## Spike results

### Streaming client (Groups 5–6 prep, 2026-12-21)

- Initial InnerTune pin (2024 clients) fails on current YouTube:
  IOS player endpoint returns HTTP 400, `YouTube.player()` throws
  before fallback clients run. Search (WEB_REMIX) still worked.
- Re-pinned to InterTune's innertube (2026-12-20 HEAD, maintained
  fork of the same lineage). Live probe from this machine:
  - VISIONOS / ANDROID_VR without a fresh visitorData: `LOGIN_REQUIRED`
    bot check.
  - VR with fresh visitorData: still `LOGIN_REQUIRED`.
  - IOS with fresh visitorData: playability OK, but stream URLs return
    HTTP 403 on download (proof-of-origin enforcement since Aug 2026).
  - **VISIONOS with fresh visitorData: OK, direct URLs, no decipher
    needed** — this is the working unauthenticated path, encoded as
    the first client tried in `InnertubeStreamingRepository`
    (fallbacks: ANDROID_VR_NO_AUTH, IOS; decipher via NewPipeUtils
    when a format carries a signatureCipher).

### USB DAC (Group 6) — integration built, hardware spike pending

- Test DAC: iBasso DC04U (see Test hardware). Android host device still to be named.
- libusbdac 0.3.0 integrated behind `UsbDacController` +
  `RoutingAudioSink` (native `libusbnative.so` present in per-ABI
  APKs, release builds pass R8 + size gate). Direct-route verification
  on real DAC hardware remains outstanding (see hardware checklist).

### Playback decoder finding (Group 4, 2026-12-21)

- On the stock Android 8.0 (API 26) emulator image, requesting float PCM
  output (`setEnableAudioFloatOutput(true)` / `DefaultAudioSink
  .setEnableFloatOutput(true)`) hard-crashes the app process: native
  SIGSEGV in `libstagefright` `DataConverter::convert` on the
  `MediaCodec_loop` thread, reproduced within 2 Next presses (3/3 runs)
  with 16-bit mono WAVs. With float output off, 16 Next presses ×2 runs
  were clean.
- Mitigation: float output is enabled only on API 29+ (`PlaybackController
  .FLOAT_OUTPUT_SUPPORTED`). Not yet verified on any API 28+ device —
  re-check on the real DAP once its model/Android version is known
  (rapid Next presses, WAV + MP3 + FLAC, 16- and 24-bit).
- Consequence to confirm on hardware: with float off, 24-bit sources on
  the built-in (non-USB) path are not float-processed; the USB-DAC route
  is unaffected by this flag but still needs its own spike.

### Streaming verification (Group 5, 2026-12-21, API 26 emulator)

- Signed-out search ("daft punk") returned real songs/albums/artists
  with artwork; a result streamed with title/artist/artwork/duration.
  A local track then played on the same ExoPlayer instance (one
  `ExoPlayerImpl: Init` per process).
- Offline behaviour was simulated by rejecting the app's UID at the
  network layer (`iptables -m owner --uid-owner … -j REJECT`), because
  the emulator cannot toggle airplane mode. This exercises the
  "connected but unreachable" path: the error appears after the 15 s
  stream-lookup timeout. A real no-network state (airplane mode) takes a
  separate fast path (`isNetworkAvailable`) that fails immediately; that
  path is not yet exercised on a device.
- Defects found and fixed: stream lookup could hang forever in
  "buffering" (ExoPlayer retried failed loads with backoff and the
  innertube calls swallow coroutine cancellation); search ran its three
  queries serially (3× the wait). Now: 15 s hard deadline, no player
  retry for unresolvable streams, no auto-skip when the service itself is
  unreachable, Play retries, searches run concurrently.
- Not exercised through the UI: a single queue containing both stream
  and local items (there is no "add to queue" action yet; each list is
  homogeneous). The data source handles both per item.

### Reference check, release build and size (Group 8, 2026-12-21)

All on the API 26 AOSP x86_64 emulator (CPU-rendered; indicative, not
ARM DAP numbers). Fixture: 5,000 tagged MP3s (+77 other audio rows).

- Cold start (force-stop, `am start -W`): TotalTime 776–873 ms; library
  browsable ("Fully drawn", via `reportFullyDrawn`) +1.16–1.24 s on the
  debug build; +0.52 s on the minified release build. Limit: 5 s.
- Fling stats: Songs 1005 frames, p50 6 ms / p90 8 ms / p99 24 ms, 3.2%
  janky; coverflow (500 albums) 569 frames, p99 18 ms, 1.2% janky;
  albums list p99 12 ms. PSS ~69 MB.
- Release: R8 initially failed on `java.beans.*` references from Rhino
  (NewPipeExtractor); fixed with `-dontwarn` rules in
  `app/proguard-rules.pro`. Signed per-ABI APKs: arm64-v8a 3.38 MiB,
  armeabi-v7a 3.24 MiB, both pass the 30 MiB gate and verify with
  apksigner. A release x86_64 build (temporary split, same signing)
  installed and ran on the Google-free image: browse, stream search +
  playback, LRCLIB lyrics, no crashes.
- Not done: API 37 smoke test (image will not boot headless here) and
  anything on real ARM hardware.

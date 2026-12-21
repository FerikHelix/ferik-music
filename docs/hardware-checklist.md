# Manual Verification Checklist — create-music-player-app

Items are checked only when actually exercised. Emulator results are
recorded separately from real-hardware results; emulator evidence does
not substitute for the DAC rows.

## Automated (this machine)

- [x] Unit tests: `./gradlew :app:testDebugUnitTest` — 44 tests pass
  (Track fallbacks + album grouping, A–Z index, duration format, queue
  policy, LRC parser, ID3 USLT + FLAC Vorbis embedded lyrics, LRCLIB
  parsing + mocked-server request/fallback tests, artwork palette and
  decode sizing).
- [x] Release build: signed per-ABI APKs pass `scripts/check-size.sh`
  (arm64-v8a 3.38 MiB, armeabi-v7a 3.24 MiB; limit 30 MiB) and verify
  with apksigner (v2). Signed with a throwaway key for this check — the
  real key comes from `keystore.properties` (see README).
- [x] Clean-clone build following only the README (`assembleDebug` +
  unit tests).

## Emulator — API 26 AOSP (x86_64, no Google services), verified 2026-12-21

- [x] Cold start to browsable library: 5,077-track library, `am start -W`
  TotalTime ~0.8 s, "Fully drawn" +1.2 s (debug) / +0.5 s (release)
- [x] Songs/Artists/Albums/Genres browsing + detail screens
- [x] A–Z index drag jumps to letter
- [x] Coverflow swipe centres next album; tap opens album
- [x] Scroll smoothness, 5k songs / 500 albums: p99 24 ms / 18 ms,
  janky 3.2% / 0.7% (CPU-rendered emulator: indicative only)
- [x] Local playback + position advances; auto-advance in background
- [x] Background/screen-off playback + media notification (Previous /
  Pause / Next, tap opens app); media keys work
- [x] Shuffle, repeat off/all/one, audio-focus interruption (call),
  skip-on-error
- [x] Mini-player persists across tabs
- [x] Player artwork palette follows the cover
- [x] Light/Dark themes + 1.3x font scale
- [x] Sidecar synced lyrics highlight + tap-to-seek + auto-scroll
- [x] Embedded (ID3 USLT) lyrics, plain lyrics, no-lyrics state
- [x] Streamed-track lyrics (LRCLIB) + offline cache replay
- [x] YouTube search (signed out) + stream playback + mixed local/stream
  use of the single player
- [x] Offline (app network blocked): stream/search errors shown, local
  browsing + playback unaffected. Real airplane mode (instant-fail path)
  not exercised: the emulator cannot toggle it.
- [x] Audio-output screen: no-DAC state, bypass off by default, honest
  fallback route
- [x] Release (R8-minified) build installs and runs on a no-Play-services
  image: browse, stream, lyrics, playback
- [ ] Current-API (API 37) emulator smoke test — the API 37 image does
  not boot headless on this machine (stays "offline"); run on any
  modern phone instead.
- [ ] Notification permission prompt (API 33+) and foreground-service
  type (API 34+): reviewed in code only; needs an API 33+/34+ device.

## Real hardware — iBasso DC04U (you test)

Hosts: the Snowsky Disc is not Android, so use an Android phone/tablet
with USB-C. Note its model + Android version here and in
`docs/spike-notes.md`.

- DAC: iBasso DC04U · Android host: _fill in_ · Android version: _fill in_

Install the matching per-ABI release APK (`app-arm64-v8a-release.apk`
on nearly all current phones).

1. [ ] Plug in the DC04U: the Audio output screen lists it by name with
   its capabilities; the Android USB permission prompt appears once.
2. [ ] Bypass toggle is off by default; the first time it is turned on a
   volume warning is shown.
3. [ ] With bypass on, play a 16-bit/44.1 kHz file: route reads
   "Direct USB bypass" (never claimed while the normal path is active).
4. [ ] Play a higher-rate/bit-depth file (24-bit/96 or 192 kHz if you
   have one): either direct USB, or a fallback with a stated reason —
   and playback continues either way.
5. [ ] Pause, and take audio focus from another app: the DAC is released
   (other apps can use it); resuming reclaims it.
6. [ ] Unplug mid-track: no crash, playback continues on the normal
   route (or pauses cleanly), UI reverts to "no DAC". Plug back in: it
   is detected again, nothing wedged.
7. [ ] Repeat 6 a few times quickly (plug/unplug stress).
8. [ ] Check volume behaviour: note whether the phone volume keys affect
   the DC04U in bypass mode.
9. [ ] Also on the same host: SD-card library scan (if it has a slot),
   screen-off playback, notification controls, cold start < 5 s with a
   large library, API 33+/34+ notification permission and foreground
   service behaviour.

Report back: host model + Android version, which steps pass/fail, and
the route text shown on step 3/4. Failures go in `docs/spike-notes.md`
under "USB DAC".

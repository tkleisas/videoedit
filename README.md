# VideoEdit

[![CI](https://github.com/tkleisas/videoedit/actions/workflows/ci.yml/badge.svg)](https://github.com/tkleisas/videoedit/actions/workflows/ci.yml)
[![License: GPL-3.0-only](https://img.shields.io/badge/license-GPL--3.0--only-blue.svg)](LICENSE)

A local-first video editor for Android phones and tablets, built with Kotlin,
Jetpack Compose and a native C++ GL renderer. The jog dial is a primary input:
scrub, trim and zoom without leaving the timeline.

**Status: 1.5.0.** The adaptive Compose shell, immutable timeline model, undo,
jog interaction, multi-project persistence, SAF import, trim handles, native
MediaCodec → SurfaceTexture → GL preview, audio, transitions, PiP/overlay,
MP4/GIF and WebM/VP8+Opus export are working on physical phones and tablets.
No network access, accounts or analytics.

```
Landscape / tablet
┌──────────────────────────────┬─────────────────────┐
│                              │   ┌─────────────┐   │
│  Preview (project canvas)    │   │   JOG  ◉    │   │
│  native GL surface           │   └─────────────┘   │
│                              │  ⏮ ◀ ▶ ⏭  ✂ ⧉ ↶ ↷  │
├──────────────────────────────┴─────────────────────┤
│ Timeline   V1 ▓▓▓▓│▓▓▓▓▓  V2 …   A1 ♪♪♪   S1 CC   │
└────────────────────────────────────────────────────┘
```

## Features

- Compose UI with landscape/tablet and portrait layouts.
- Native `TextureView` → EGL → GLES 3.0 preview, with hardware MediaCodec
  decode, SurfaceTexture external textures and frame-accurate scrub.
- Reusable jog dial: scrub, trim, zoom, fine mode, velocity, haptics, hub
  transport.
- Immutable project model with rational frame rate, integer-microsecond time,
  split/trim-in/trim-out operations, snapshot undo.
- Timeline canvas with clips, **cached video thumbnails**, a schematic audio
  waveform lane, subtitle cues, ruler, playhead, tap-to-seek/select, draggable
  trim handles and magnetic clip reordering (MOVE jog mode or header buttons;
  contiguous starts, transitions that no longer touch are dropped).
- Versioned project JSON, atomic project store and debounced autosave. The
  **Projects** dialog creates projects with a chosen canvas/frame rate and opens,
  renames, duplicates or deletes saved projects. Startup resumes the newest edit.
- SAF import menu for video, overlay/PiP video, music/audio and `.srt`
  subtitles, with persistent URI permissions and real metadata (duration, size,
  rotation, frame rate, audio presence).
- Music clips on A1 with waveform; subtitle cues on S1 with a live preview
  overlay, an in-app subtitle editor (add/edit text, timing, style) and SRT
  burn-in during export. Preview audio uses OS-mixed MediaPlayer layers.
- Export is H.264/HEVC video plus AAC-LC 48 kHz stereo. Audio mixdown includes
  music and embedded video audio with volume/fades (10-minute mixdown cap for
  now).
- PiP/overlay video on a second video track (V2), imported at the playhead
  with a lower-right 35% default transform. V2 is composited above V1 in
  preview and export and can be transformed, trimmed and moved independently.
- Crossfade, dip-to-black, dip-to-white, wipe-left/right and
  slide-left/right transitions with a 0.3/0.5/1.0 s duration picker, blended
  by a two-layer native GL compositor in preview and export; timeline
  transition markers and a one-tap **TR** action. Transition audio follows the
  same envelope: outgoing fades before the cut, incoming fades after it.
- Export presets: 1080p/720p, H.264 or HEVC, 16:9/9:16/1:1/4:5 output
  canvas, project/24/25/30 fps, AAC audio. Project content is letterboxed into
  the chosen canvas. 60 fps is not offered because this encoder path drops
  frames above 30.
- MP4, WebM/VP8+Opus or GIF output. WebM is offered only when the device
  exposes both a VP8 encoder and an Opus encoder; it carries 48 kHz stereo
  audio and is verified on the TB361FU tablet.
- GIF export uses the same native render graph with an offscreen ImageReader:
  a 480 px short-side cap (854×480 for 16:9), 10 fps, fixed 256-colour palette,
  15 s max, silent. Subtitle burn-in and PiP are included.
- HDR sources are detected at import (PQ/HLG transfer or BT.2020 primaries),
  tagged **HDR** on the clip and in the import status. The native shader
  tone-maps PQ/HLG/BT.2020 to SDR in preview, MP4, WebM, GIF and overlay
  layers, with BT.2020→BT.709 conversion. 8-bit HLG/PQ clips and a true 10-bit
  AV1 HDR10 clip are device-verified; HEVC Main10 remains unavailable on both
  test devices.
- Export is owned by an application-level controller and a media-processing
  foreground service, with an ongoing progress notification; it keeps running
  when the editor is backgrounded or the activity is recreated. Cancel from the
  notification or the on-screen progress banner.
- Export is rendered frame by frame and bounded by encoder output rather than
  wall-clock time. The previous real-time pacing is removed; stalls fail
  explicitly, cancellation is checked inside the drain, and the muxed video is
  re-read to reject dropped frames or non-monotonic timestamps. A 1080p 18 s
  export validated 540/540 frames.
- Background 720p editing proxies for >1280 px sources via Media3 Transformer;
  preview prefers the proxy cache, export always reads originals. The cache is
  LRU-evicted to 512 MB and missing proxies fall back to originals.
- Pure `RenderPlanBuilder` resolving clips, source time, fades, transitions
  and subtitles for a frame; the native renderer resolves the active layer and
  seeks its decoder to the mapped source time.
- MP4 export at the chosen canvas and frame rate, rendered by the native GL
  engine into a MediaCodec encoder surface and muxed with MediaMuxer.
- Adaptive launcher icon, settings dialog (full screen, keep screen on, jog
  haptics, 90% safe-area guides), timeline −/+ and pinch zoom, hold-to-boost
  ×10/×100/×1000 jog rates, and free frame-by-frame clip nudges that preserve
  gaps.
- Per-clip transform inspector (scale 25–400%, rotation with ±90° snaps,
  normalized X/Y), applied by the native GL renderer in preview and export.
- 188 JVM tests plus native host tests and two device export-pixel regressions,
  CI and tag-driven releases. Device verification:
  [docs/DEVICE_SMOKE_TEST.md](docs/DEVICE_SMOKE_TEST.md).

## Known limitations

- HDR (PQ/HLG/BT.2020) sources are tone-mapped to SDR. 8-bit HLG/PQ and true
  10-bit AV1 HDR10 are verified; the RMX3760 and TB361FU expose no HEVC Main10
  decoder, so HEVC HDR10 playback is unverified. HLG/PQ curves are a compact
  single-pass tone map, not a colour-managed HDR pipeline.
- WebM requires both VP8 and Opus encoders. It is verified on TB361FU; MP4
  remains the most portable option and is the fully verified path everywhere.
- Export throughput is encoder-bound and uses explicit backpressure. Output
  fps is limited to project/24/25/30; 60 fps still drops frames on the test
  phone.
- Audio mixdown is capped at 10 minutes, and clip speed != 1 is not pitch/time
  stretched yet.
- One base video track plus one overlay track; V2 is hidden while a V1
  transition owns both decoders.
- A wider device lab, HEVC Main10 HDR10 verification and the Play Store listing
  remain future work.

## Build

Requirements: JDK 17, Android SDK 36, NDK `27.2.12479018`, CMake `3.22.1`.

```bash
echo 'sdk.dir=/path/to/Android/Sdk' > local.properties
./gradlew :app:assembleDebug
```

The APK is arm64-v8a, minSdk 29, and installs on phones and tablets.

## Test

```bash
./gradlew :domain:test :app:testDebugUnitTest
./scripts/test-native.sh
```

Testing policy: [TESTING.md](TESTING.md). Architecture and release process:
[ARCHITECTURE.md](ARCHITECTURE.md). Contribution rules:
[CONTRIBUTING.md](CONTRIBUTING.md).

## Releases

Latest: [v1.5.0](https://github.com/tkleisas/videoedit/releases/tag/v1.5.0)
(project browser, native overlay reactivation, export lifecycle hardening).
Versioning is SemVer from annotated tags. Pushing a `vMAJOR.MINOR.PATCH` tag
builds signed release artifacts and publishes a GitHub Release:

```bash
git tag -a v1.1.0 -m "VideoEdit 1.1.0"
git push origin v1.1.0
```

Releases are signed with the repository's stable release key, so successive
versions install over each other. Without the signing secrets the workflow
falls back to a debug-signed APK and prints a warning. Keystore backup and
secret names are documented in
[ARCHITECTURE.md](ARCHITECTURE.md#versioning-and-release).

## Credits

- **tkleisas** — project creator, product direction, development and device
  verification.
- **OpenCode / DeepSeek** — AI-assisted implementation, reviews and debugging.
- **Kimi Code / Moonshot AI** — AI-assisted implementation, testing,
  documentation and release preparation.

## License

GPL-3.0-only. The editor is intended to remain free software; if you ship a
modified version, publish the corresponding source.

# VideoEdit

[![CI](https://github.com/tkleisas/videoedit/actions/workflows/ci.yml/badge.svg)](https://github.com/tkleisas/videoedit/actions/workflows/ci.yml)
[![License: GPL-3.0-only](https://img.shields.io/badge/license-GPL--3.0--only-blue.svg)](LICENSE)

A local-first video editor for Android phones and tablets, built with Kotlin,
Jetpack Compose and a native C++ GL renderer. The jog dial is a primary input:
scrub, trim and zoom without leaving the timeline.

**Status: 0.1.0 scaffold.** The adaptive Compose shell, immutable timeline
model, undo, jog interaction, timeline canvas and Android EGL/GLES preview
surface are working. Decode, compositing, audio and export are the next
milestones. No network access, accounts or analytics.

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

## What works in 0.1

- Compose UI with landscape/tablet and portrait layouts.
- Native `SurfaceView` → EGL → GLES 3.0 preview (test pattern, playhead).
- Reusable jog dial: scrub, trim, zoom, fine mode, velocity, haptics, hub
  transport.
- Immutable project model with rational frame rate, integer-microsecond time,
  split/trim operations, snapshot undo.
- Timeline canvas with clips, audio waveform placeholder, subtitle cues,
  ruler, playhead, tap-to-seek/select.
- System Photo Picker import entry point (media pipeline next).
- JVM unit tests, seeded property tests, native host time tests, CI and
  tag-driven releases.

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

Versioning is SemVer from annotated tags. Pushing `v0.1.0` builds signed
release artifacts and publishes a GitHub Release:

```bash
git tag -a v0.1.0 -m "VideoEdit 0.1.0"
git push origin v0.1.0
```

Without signing secrets the release workflow falls back to a debug-signed
APK and prints a warning. Signing secrets are listed in
[ARCHITECTURE.md](ARCHITECTURE.md#versioning-and-release).

## License

GPL-3.0-only. The editor is intended to remain free software; if you ship a
modified version, publish the corresponding source.

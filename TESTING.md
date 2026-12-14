# Testing

The project is **test-driven for logic**. UI rendering is verified at the
seams, and native/device tests cover what cannot run on the JVM. A feature is
not done because it compiles; it is done when the failing test that describes
it passes.

## TDD workflow

1. Write the smallest failing test that expresses the behaviour.
2. Make it pass with the simplest implementation.
3. Refactor while the test stays green.
4. Add edge cases (empty, negative, overflow, boundary frame, end of timeline).
5. Only then wire it into Compose/JNI.

Rules:

- Every pure function in `:domain` and every pure state helper in `:app` has
  tests.
- Every bug fix starts with a regression test that fails on the old code.
- No `Thread.sleep`, wall-clock dependence or unseeded randomness in tests.
  Inject a clock or use frame ticks.
- Tests are named for behaviour: `split_preserves_source_mapping`, not
  `testSplit2`.
- One assertion family per test; a failing test should name the broken rule.

## Test pyramid

| Layer | Location | Runs | What it covers |
|---|---|---|---|
| Domain unit | `domain/src/test` | JVM, every CI run | time, fps, project model, split/trim, undo, jog mapping, serialization |
| App unit | `app/src/test` | JVM, every CI run | playback clock, timeline window, export options, GIF LZW, proxy eviction, metadata mapping |
| Native host | `engine/src/test/cpp` | CMake/CTest, every CI run | timebase, frame selection, transform math |
| Compose UI | `app/src/androidTest` (planned) | device/emulator | gestures, semantics, adaptive layout, jog callbacks |
| JNI/EGL contract | `engine/src/androidTest` (planned) | device | surface lifecycle, engine create/destroy, leak cycles |
| Golden frames | `app/src/androidTest` | device matrix | decoded overlay pixels before/after MP4 and WebM transitions |
| Export validation | device instrumentation + manual `ffprobe` | release/manual | overlay lifecycle, duration, frame count, A/V offset, codec/container metadata |

### Current coverage

- `TimeTest`: 30 fps, 29.97 rational rates, frame-start round-trip, timecode
  rollover, invalid rates/canvases.
- `TimelineOpsTest`: razor splits, source mapping, trim-in/out clamping,
  append, transition cleanup, duration.
- `TimelinePropertyTest`: 250 seeded splits and 250 seeded trims per run.
- `RenderPlanTest`: source-time mapping, speed, centred transitions, V2 overlay
  ordering, transform propagation, fades, transition audio gating, muted/hidden
  tracks, subtitles, frame lookup and duration extension.
- `ProjectCodecTest`/`ProjectStoreTest`: versioning, validation, atomic writes,
  rename/duplicate isolation, corrupt-file isolation, newest-first listing.
- `ReorderTest`: first/last/middle moves, clamping, contiguous starts,
  source preservation, transition cleanup.
- `MoveClipTest`: free frame moves, gap preservation, neighbour clamping,
  source preservation and transition cleanup.
- `JogMathTest`: rate multipliers, fine-mode override and velocity curves.
- `TransformMathTest`/`layer_transform_test`: domain clamps, rotation snaps,
  aspect-correct native NDC matrix.
- `AudioFadeTest`: volume/fade envelope shared by the audio mixdown.
- `TransitionAudioTest`: linear gain envelope inside the transition window,
  outgoing/incoming roles, full gain outside, and tiny durations.
- Device transition verification: two decoders active in preview; exported
  frame at the cut is a 50/50 blend of both source patterns; wipe shows a hard
  vertical boundary; dip is black or white at the midpoint; slide places the
  incoming source on the leading half in preview and export.
- `SrtParserTest`: standard/BOM/CRLF/dot-ms SRT, multiline text, malformed
  blocks, ordering.
- `SubtitleOpsTest`/`SubtitlePlanTest`: cue add/update/delete/sorting and
  active-cue selection at boundaries.
- `TextureRotation`/`FrameSelectionPolicy`/`SourceRequestPolicy` host tests:
  decoder rotation, target/preroll selection, coalesced source commands.
- `ExportPlanTest`: frame count, NTSC timestamps, tail coverage.
- `ExportOptionsTest`: 1080p/720p and 16:9/9:16/1:1/4:5 dimensions, MP4 codec
  MIME/audio, WebM VP8+Opus selection, the GIF 480 px cap, and fps override.
- `GifEncoderTest`: GIF89a header/palette/loop, a mini GIF reader with LZW
  decoding for known pixels and frame count, one-pixel frames, and a 96×96
  frame that forces LZW code-size growth (the case that broke ffmpeg/Pillow
  until the encoder switched widths one code later).
- `export_timeline_test` (C++): active clip and source-time mapping at clip
  boundaries and speed.
- `SerializationTest`: full project round-trip including value-class time.
- `UndoStackTest`/`UndoStackLimitTest`: redo branch clearing and bounded history.
- `JogMathTest`: slow/medium/fast detents, fine override, zoom clamping.
- `PlaybackClockTest`: end-of-timeline stop, restart, zero duration, bad delta.
- `TimelineWindowTest`/`TimelineGeometryTest`/`TimelineReorderGeometryTest`:
  zoom, hit testing, trim handles, target slot calculation.
- `MediaRefMapperTest`/`MediaRefTest`: rotation normalisation, metadata
  mapping, bad input, HDR flag/kind preservation and the legacy
  `isHdr`→PQ migration.
- `ProxyCacheTest`: LRU plan under/at/over the byte budget, oldest-first order,
  and zero-budget eviction.
- `EncoderDrainPolicyTest`: nonempty/config/empty output behavior, deadlines
  enforced for every continuing event, one-format-change rule, premature EOS,
  valid EOS at the deadline, and explicit stall failures.
- `GifTimingTest`: fixed 10 fps frame count/time mapping independent of the
  project frame rate.
- `AudioPlanTest`: audible video/audio tracks, mute/hidden handling.
- `ThumbnailNamingTest`: deterministic cache keys, unique per-invocation temp
  files, and eviction filtering that ignores active writes.
- `ExportOverlayTest` (device): V2 spans a complete V1 transition; decoded blue
  overlay pixels are asserted before and after the transition in MP4 and WebM.
- `PcmFrameTest`: multichannel pointer advancement, mono duplication and
  preroll/tail range boundaries.
- `EditorStateProjectTest`: clean transient/history reset on project switches and
  timeline-position preservation on rename.
- `ExportGateTest`: single-owner export, cancellation holding ownership until
  cleanup, and restart after finish.
- `timebase_test`/`seek_policy_test` (C++): host-side rational time math,
  frame round-trip and scrub seek policy.
- `frame_selection_test`/`source_request_test` (C++): long-GOP preroll,
  exact target selection, B-frame ordering, EOS fallback and render-thread
  clear/reopen request generations.
- `texture_rotation_test` (C++): display aspect and centered texture transforms
  for 0°, 90°, 180° and 270° metadata rotation.
- Device smoke test: SAF import, MediaCodec decode, scrub, trim, playback,
  persistence, audio/AAC, transitions, PiP, GIF, HDR (including 10-bit AV1),
  WebM/VP8+Opus, bounded encoder backpressure, 24 fps and background export
  verified on TB361FU and RMX3760. The v1.5.0 debug build and project workflow
  are verified on TB361FU; latest signed-release evidence covers v1.4.1. See
  [docs/DEVICE_SMOKE_TEST.md](docs/DEVICE_SMOKE_TEST.md).

## Running

```bash
# JVM tests
./gradlew :domain:test :app:testDebugUnitTest

# Native host tests
./scripts/test-native.sh

# Everything CI runs
./scripts/test-native.sh
./gradlew :domain:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Device export lifecycle tests run with:

```bash
./gradlew :app:connectedDebugAndroidTest
```

## Coverage targets

| Area | Target | Rationale |
|---|---|---|
| `:domain` | ≥ 90% lines | edit correctness is the product |
| Pure app helpers | ≥ 80% | math and state transitions |
| Native `core/` | ≥ 80% | frame/audio math |
| Compose/EGL glue | measured, not gated | verified by UI/device/golden tests |

Do not chase coverage with getter tests. Uncovered lines in error paths need a
reason, not a blanket exclusion.

## Golden frames and exports

`ExportOverlayTest` provides the first decoded-pixel export regression. Golden
tests follow these rules:

- Render a fixed project (solid colours, known transition, known subtitle) at
  fixed timestamps. Compare RGBA8 frames with a small per-channel tolerance or
  SSIM; never compare compressed screenshots across GPU vendors.
- Use an agnostic software reference where possible (`swiftshader`/host tests)
  and treat device-specific GPU output as a separate compatibility suite.
- Export tests assert: container/codec, duration within one frame, expected
  frame count, audio stream presence, subtitle burn-in at sampled frames, and
  A/V offset below 1 frame.
- Keep golden assets small and generated from source scripts; review changed
  goldens like code.

## CI tiers

| Tier | Trigger | Contents |
|---|---|---|
| PR/push | every change | domain/app unit tests, native host tests, lint, debug APK |
| Device | nightly/manual (planned) | instrumentation, JNI lifecycle, golden frames |
| Release | `v*.*.*` tag | all tests, lint, signed APK/AAB, GitHub Release |

Flaky tests are bugs. Quarantine with an issue, do not silently retry.

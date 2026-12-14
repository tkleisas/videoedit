# Architecture

Status: **1.5.0**. The Compose shell, timeline model, jog interaction, native
EGL/GLES preview, persistence, SAF import, trim, render plans, hardware decode,
audio mixdown, transitions, PiP/overlay, HDR tone mapping and MP4/WebM/GIF
export are in place and verified on physical phones and tablets. A wider device
lab, HEVC Main10 HDR10 verification and the Play Store listing remain future
work.

## Product decisions

| Area | Decision |
|---|---|
| Platform | Android phones and tablets, minSdk 29, targetSdk 36, arm64-v8a first |
| UI | Jetpack Compose, adaptive landscape/portrait and tablet layouts |
| Preview | Native C++ GL compositor (`TextureView` → EGL → GLES 3.0), not a player trick |
| Export | Same render graph as preview: MP4/H.264/HEVC/AAC, WebM/VP8+Opus (encoder-dependent), GIF/ImageReader |
| Scope | Base V1 + optional PiP V2, one audio track, cuts, trim, split, transitions, subtitles, HDR tone mapping |
| Time | Integer microseconds + rational frame rate; no float seconds for edits |
| Media access | SAF `OpenDocument` + persistable URIs; Photo Picker/MediaStore browser planned |
| Native toolchain | C++20, NDK 27.2, CMake; 16 KB page-size compatible |
| License | GPL-3.0-only |
| Versioning | SemVer from annotated git tags (`vMAJOR.MINOR.PATCH`) |
| Tests | TDD for pure logic, seeded property tests, native host tests and device export-pixel regressions |

## Principles

1. **One render graph for preview and export.** The preview must be WYSIWYG.
   A separate "export-only" compositor is how A/V sync and transition bugs are
   born.
2. **Kotlin owns intent, C++ owns pixels.** The project model, undo, hit
   testing, permissions, UI, audio mixdown, subtitle rasterization and export
   muxing live in Kotlin. Hardware decode, GL compositing and tone mapping live
   in native code. JNI is a thin, versioned boundary.
3. **Immutable edits.** `Project` values are replaced, never mutated. Undo is a
   bounded snapshot stack. This removes a whole class of timeline corruption.
4. **Pure logic first.** Time math, jog mapping, playback clock, zoom window
   and render-plan construction are pure functions with unit tests. Compose and
   Android are adapters around them.
5. **No god classes.** Hard review limits: 400 lines per class, 500 per file,
   60 lines per function. A class should have one reason to change. The native
   `Engine` is lifecycle and transport only; it does not decode or composite.
6. **Explicit ownership.** FDs, surfaces, GL textures, decoder output buffers
   and JNI handles have one owner and one release path. Kotlin calls never
   block the render thread.
7. **Fail at boundaries.** Validate project data, media metadata and JNI
   parameters as they enter the system. Prefer a visible error state over a
   half-rendered frame.

## System overview

```
┌──────────────────────────────────────────────────────────────┐
│ app/                                                         │
│  MainActivity → EditorScreen                                  │
│  EditorState (orchestrator)                                  │
│    ├─ timeline edits + undo ────────► domain/                │
│    ├─ PlaybackClock / TimelineWindow │ (pure, tested)        │
│    └─ JogMath ───────────────────────┘                       │
│  PreviewPanel ── TextureView ── JNI ──► engine/              │
└──────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────▼────────────────────────────────┐
│ engine/ C++20                                                │
│  Engine: lifecycle, render thread, transport atomics         │
│  EglCore: EGL display/context/surface                        │
│  VideoSource: MediaCodec → SurfaceTexture → external texture │
│  GlCompositor: transforms, transitions, HDR tone mapping     │
│  ExportSession: same graph → encoder/ImageReader surface     │
└──────────────────────────────────────────────────────────────┘

app/ also owns preview audio (MediaPlayer layers), the offline PCM
mixdown/AAC encoder, GIF/LZW output, subtitle rasterization and export muxing.
```

## Modules

```
:app      Compose UI, state holders, SAF/media adapters, permissions
:domain   Pure Kotlin: project model, time, timeline ops, jog math, undo
:engine   JNI wrapper + native GL renderer/export session
```

Dependency rule: `:app → :domain`, `:app → :engine`, and `:engine` must not
depend on Compose or UI. `:domain` must not depend on Android. Media access
adapters live in `:app` for now; extract them to `:media` when a second
frontend or a second consumer appears.

## Editing model

- `Project` is a versioned serializable value. Media is referenced by URI and
  metadata, never copied into the project file.
- `Track` is `VIDEO`, `AUDIO` or `SUBTITLE`. A project normally has V1 and an
  optional V2 overlay/PiP track plus A1 and S1. Tracks are ordered; compositing
  order is bottom-to-top, so V2 draws above V1.
- Overlay clips are imported at the playhead onto V2 with volume 0.8 and a
  default transform (scale 35%, lower-right). They use the same clip,
  transform, trim and nudge operations as V1. Export tags V2 clips as overlay
  layers and keeps the base track on the transition path. Clip-owned textures
  persist across decoder deactivation/reactivation after a transition.
- `Clip` stores `sourceIn`, `sourceOut`, timeline `start`, speed, volume,
  fades and a transform. `duration` and `end` are derived.
- `Transition` references two adjacent clips and consumes handles. Render
  planning and native export clamp transition sampling to available media
  handles; overlapping clips are rejected.
- Subtitle cues are stored on the subtitle track with start/end microseconds
  and a style. SRT import (`SrtParser`), an in-app cue editor, a live Compose
  preview overlay and export burn-in are implemented. Burn-in rasterizes the
  active cue to an ARGB bitmap, uploads it as a GL texture and composites it
  with premultiplied alpha over the encoder frame.
- Audio imports append to the audio track with a waveform and fades. Preview
  audio uses one MediaPlayer per active render-plan audio layer (video audio +
  music), mixed by the OS.
- Export audio is a Kotlin mixdown: each audio-track clip and embedded video
  audio is decoded to 48 kHz stereo, mixed with volume/fades, written as WAV,
  encoded AAC-LC, and muxed with the video track. Video clips meeting at a
  transition use `TransitionAudio`: outgoing gain falls from 1 to 0 over the
  window while incoming rises from 0 to 1, following the clips' real ranges.
  Preview uses the same gains from the render plan. PCM decoding consumes each
  frame before pruning preroll and skips extra channels after the first two, so
  multichannel sources stay aligned. AAC/Opus encoding and the mixdown check
  coroutine cancellation and have deadlines. The mixdown is capped at 10
  minutes until the streaming path lands. Clip speed != 1 is not pitch/time
  stretched yet.
- **Time:** `Micros` is an inline value class. `Fps` is rational. Frame starts
  are converted with exact rational math, rounded up to the next microsecond so
  a frame never starts inside the previous one. UI stepping uses frame indices,
  not repeated `+ frameDuration`.
- **Reorder:** magnetic within a track. The clip is removed/inserted at the
  target slot, starts are recomputed contiguously from zero, source ranges are
  preserved, and transitions whose clips are no longer adjacent are dropped.
- **Free nudge:** MOVE jog mode moves a clip on the frame grid without moving
  neighbours; gaps are preserved and the move is clamped by adjacent clips.
- **Settings:** device preferences (full screen, keep screen on, jog haptics,
  90% safe-area guides) are stored outside the project and do not participate
  in undo.
- **Timeline zoom:** 1×–12×, via header −/+, pinch or the ZOOM jog mode; the
  window follows the playhead and zoom is UI-only.
- **Transforms:** per-clip scale/rotation/translation live in the normalized
  `Transform` model. The native `core/LayerTransform.h` builds an
  aspect-correct NDC matrix consumed by the GL vertex shader in preview and
  export; domain and native clamps match (25–400%, ±180°, translation ±1).
- **Undo:** `UndoStack<Project>` with a 100-snapshot default. Every edit goes
  through `EditorState.edit`, which records the pre-edit value and clamps the
  playhead.
- **Persistence:** project JSON in app storage, atomic write (temp + rename),
  schema version plus defaulted-field migration on load. Autosave after a
  debounced idle period. The Projects dialog lists newest-first summaries and
  creates, opens, renames, duplicates and deletes project files. Switching
  projects flushes the active save and resets playback, selection, gestures and
  history; opening checks original-media availability. Missing media falls back
  to the native test pattern; an explicit relink picker is future work.

## Native engine and audio decomposition

Current engine classes:

| Class | Responsibility |
|---|---|
| `Engine` | preview render thread, surface lifecycle, transport atomics |
| `EglCore` | EGL display/context/surface only |
| `VideoSource` | MediaCodec decode, seek/frame selection, SurfaceTexture updates |
| `GlCompositor` | layer matrices, opacity/transitions, HDR tone mapping, subtitles |
| `ExportSession` | offline frame rendering into MediaCodec/ImageReader surfaces |
| `core/Timebase.h` | pure rational time math and host tests |

Kotlin app classes own preview audio, media access and muxing:
`AudioMixdown` (PCM→WAV), `AacEncoder` for MP4, `OpusEncoder` for WebM,
`PreviewAudioEngine` (MediaPlayer layers), `VideoExporter`/`GifExporter`,
`SubtitleBurnIn`, `ProxyGenerator`, `ExportController` and `ExportService`.

A future decoder-pool/audio-sink split (`FrameScheduler`, `DecoderPool`,
`TexturePool`, `AudioMixer`, `EncoderSink`) is intentionally not present yet;
the current design keeps one preview `VideoSource` per layer and a Kotlin
export loop. **Threading:** the preview render thread owns its EGL context;
`VideoSource` performs MediaCodec work on its render-side calls; export runs on
an IO coroutine; JNI setters publish atomics and wake the render thread. No
Kotlin lock is held while native work runs.

**Scrubbing:** the frame-accurate path decodes from the nearest keyframe,
selects the requested frame and presents it. 720p editing proxies keep this
responsive on 4K sources; export always reads originals.

**Export:** the same graph renders at the selected output fps into a MediaCodec
encoder input surface. `eglPresentationTimeANDROID` sets PTS. Audio is mixed
offline to a WAV (10-minute cap), encoded to AAC-LC for MP4 or Opus for WebM.
HEVC is supported; WebM/VP8+Opus is capability-gated; GIF uses an ImageReader
and software LZW. FFmpeg is not linked in this build.

## Preview, scrub and export flows

- **Paused/scrub:** the UI maps the active clip to source microseconds through
  `RenderPlanBuilder`; the engine seeks to the previous sync frame, decodes
  forward, renders the first frame at/after the target into a SurfaceTexture and
  swaps. Near EOS, the closest preceding decoded frame is the fallback. While
  paused, rendering is driven by state-change wake-ups; texture updates stop
  after the requested frame arrives. The jog never waits for the UI to
  recompose.
- **Surface path:** a `TextureView` SurfaceTexture feeds EGL; the decoder has a
  separate SurfaceTexture attached to the render thread's GL context. This
  avoids the SurfaceView/Compose hole-punching issues found on the tablet.
- **Playing:** Kotlin owns the transport clock (`PlaybackClock`), pushes
  playhead updates, and the engine schedules frames. Preview audio is OS-mixed
  MediaPlayer layers and is not the clock yet; export audio is muxed
  independently from the video PTS.
- **Export:** Kotlin owns the MediaCodec H.264/HEVC encoder and MediaMuxer;
  `ExportSession` owns a private EGL context and renders `RenderGraph` frames
  into the encoder input surface with EGL presentation timestamps. Audio is
  mixed/encoded in Kotlin and muxed as AAC. `ExportController` owns the
  application-scoped job and progress state, while `ExportService` runs as a
  `mediaProcessing` (or `dataSync` below API 34) foreground service with an
  ongoing notification, so export survives backgrounding and activity
  recreation. The notification and the on-screen banner expose Cancel, which
  cancels the coroutine; `VideoExporter` checks for cancellation each frame and
  deletes its temp file in `finally`. The controller keeps its busy guard until
  that cleanup finishes, so a cancel-then-restart cannot race the old job. Export renders frame by frame and waits
  for a non-config encoder output buffer before feeding the next frame, which
  bounds the surface-input queue without wall-clock pacing. A pure
  `EncoderDrainPolicy` enforces an overall 5 s frame deadline and 30 s EOS
  deadline, checks cancellation each iteration, and fails explicitly on stalls.
  After muxing, `VideoExporter` re-reads the video track and rejects a frame
  count or non-monotonic timestamp mismatch. This replaced real-time pacing;
  1080p 540-frame and WebM/VP8 exports validate as 540/540. Progress is reported
  as rendered frames / total frames.
- **Frame rate:** export can resample to project, 24, 25 or 30 fps.
  `ExportPlan` drives output PTS; `VideoSource::renderFrameAt` reuses the
  current texture when the target is already covered, which avoids waiting for
  a new source frame when output fps exceeds source fps. 60 fps is not exposed
  because the encoder input surface drops frames above 30 on the test phone.
- **Containers:** MP4 carries H.264/HEVC video plus AAC-LC audio. WebM uses
  `MediaMuxer`'s WebM output, VP8 video (`video/x-vnd.on2.vp8`) and Opus audio
  (`audio/opus`) at 48 kHz stereo. `ExportCapabilities` probes both encoders and
  disables WebM when either is missing. Verified on TB361FU; MP4 remains the
  most portable path.
- **GIF:** `GifExporter` opens the same `ExportSession` against an
  `ImageReader` RGBA surface instead of an encoder, disables real-time pacing,
  reads each rendered frame, quantizes to a fixed 3-3-2 palette and streams it
  through `GifEncoder` (GIF89a, 8-bit LZW, Netscape loop). Limits: 480 px short
  side, 10 fps, 15 s, silent. `GifEncoder` is pure Kotlin and unit-tested with
  a small GIF decoder plus a code-size-growth case.
- **Transitions:** the compositor accepts up to two opacity-blended video
  layers. Preview binds two `VideoSource`s; export keeps a second decoder and
  promotes the incoming source at the cut so its SurfaceTexture is not
  reattached. Crossfade, dip-to-black/white, wipe-left/right and
  slide-left/right are wired. Dips clear to the requested colour; wipes discard
  on a moving vertical boundary; slides offset the incoming layer's source UVs
  with a transparent region outside the source. Transition layers consume
  source handles beyond clip boundaries (clamped to media duration) in preview
  and export, so the blend does not freeze at the cut. Transition kind and
  duration are selected in the TR dialog. Outside a transition the same two
  decoders render V1 + V2 overlay; an active transition temporarily owns both
  layers, so V2 is hidden for its duration and rebound when the transition ends.

## Media access and gotchas

- **Library:** SAF `OpenDocument` with persistable read permission for video,
  overlay, audio and SRT. No `MANAGE_EXTERNAL_STORAGE`. A MediaStore browse
  screen and the Photo Picker shortcut are future work; the declared media
  permissions are reserved for that browser.
- **FDs:** SAF URIs are opened in Kotlin and detached FDs are passed to native.
  Native owns and closes its duplicate. Never pass a path that only exists in
  another app's sandbox.
- **Rotation:** honour the MP4 rotation matrix for thumbnails, proxy generation,
  preview and export.
- **VFR:** phone captures are often variable frame rate. Preview/export sample
  by project-time PTS; a dedicated CFR normalisation pass is not implemented,
  so very irregular sources can show timing jitter.
- **HDR/10-bit:** the importer reads `KEY_COLOR_TRANSFER` and
  `KEY_COLOR_STANDARD` into `HdrKind` (`PQ`, `HLG`, `BT2020`). Old projects
  with only `isHdr=true` are treated as PQ. Every video layer carries its HDR
  kind through preview and export. The fragment shader applies the PQ EOTF
  (100-nit Reinhard reference), HLG inverse OETF + 1.2 OOTF, or BT.2020 SDR
  transfer, converts BT.2020→BT.709 in linear light and writes sRGB. Verified
  with 8-bit HLG/PQ clips on the RMX3760 and a true 10-bit AV1 HDR10 clip on
  TB361FU (software AV1 decoder). Both devices expose only HEVC Main/MainStill,
  so HEVC Main10 HDR10 remains unverified. A heavier colour-managed tone map
  remains future work.
- **Thumbnails:** `ThumbnailStore` extracts one representative frame per media
  URI with `MediaMetadataRetriever`, applies rotation, scales to 256 px wide,
  caches JPEGs in `cacheDir/thumbnails` with a 64 MB LRU budget, and draws them
  at the right edge of timeline video clips. Missing/unreadable media falls back
  to the test pattern without crashing.
- **Proxies:** Media3 Transformer generates a 720p H.264/AAC proxy after
  importing a source whose long side exceeds 1280 px. The proxy path is stored
  on `MediaRef.proxyUri`; preview prefers it, export always reads the original.
  Files live in `cacheDir/proxies`, keyed by SHA-256 of the URI.
  `ProxyCache.evictionPlan` is a pure LRU-by-mtime policy (oldest first) and
  `evict` deletes down to a 512 MB budget after generation and on app start.
  Missing proxies fall back to originals; export always reads originals.
- **Waveforms:** the timeline audio lane still draws a schematic waveform; a
  decoded real waveform cache is future work. Video thumbnails are implemented
  above.

## UI and jog

Landscape/tablet: preview top-left, jog + transport top-right, timeline bottom.
Portrait: preview, compact transport, timeline. `WindowSizeClass`/constraints
select the layout; the project canvas (16:9, 9:16, 1:1, 4:5) is independent of
device rotation.

The jog is a context encoder:

| Input | Action |
|---|---|
| Ring rotate | scrub by frames, trim the selected clip, zoom the timeline, nudge the selected clip by frames, or adjust the focused inspector value |
| Rate modifiers | hold ×10/×100/×1000 to scale time-based modes; fine mode forces 1 unit |
| Ring tap | cycle mode |
| Ring hold | toggle fine mode |
| Hub tap | play/pause |
| Hub hold | go to start |
| Haptics | one tick per detent at slow speed, throttled when spinning fast |

`JogMath` owns the detent→frame mapping and is unit-tested. The ring component
owns only gesture recognition and drawing.

## Testing and quality

TDD is mandatory for pure logic and bug fixes. The full policy is in
[TESTING.md](TESTING.md); coding rules and review limits are in
[CONTRIBUTING.md](CONTRIBUTING.md).

- Domain: unit + seeded property tests, serialization round-trip, time edge
  cases (`29.97`, frame-start rounding), undo limits.
- App: pure state math (`PlaybackClock`, `TimelineWindow`), export options,
  proxy eviction, GIF LZW and HDR metadata mapping. Compose UI tests and layout
  screenshots are planned.
- Native: host CTest for `core/`; device instrumentation for native export
  lifecycle and decoded MP4/WebM overlay pixels; manual EGL/MediaCodec and
  `ffprobe` verification.
- CI: 188 JVM tests, 7 native host tests, lint, debug build. Release: same gates
  + signed APK/AAB on `v*.*.*` tags.

## Versioning and release

`scripts/version.sh` is the single source of truth:

- Exact tag `v1.2.3` → version name `1.2.3`, code `10203000` plus commit offset.
- Commits after a tag → `1.2.3+N.gHASH` build metadata.
- No git → `VERSION` fallback (`1.5.0`).
- VersionCode = `major*10,000,000 + minor*100,000 + patch*1,000 + commits`
  (commits capped at 999).

Create a release with:

```bash
git tag -a v1.1.0 -m "VideoEdit 1.1.0"
git push origin v1.1.0
```

The release workflow runs tests/lint, builds `app-release.apk` and
`app-release.aab`, renames them with the version, and publishes a GitHub
Release. Signing uses the `VIDEOEDIT_KEYSTORE_BASE64`,
`VIDEOEDIT_KEYSTORE_PASSWORD`, `VIDEOEDIT_KEY_ALIAS` and
`VIDEOEDIT_KEY_PASSWORD` repository secrets. The release keystore is kept
outside the repository at `~/.config/videoedit/videoedit-release.jks` with a
mode-600 properties file; back it up separately because GitHub secrets are
write-only. Local debug builds also use that key when the four environment
variables are set, so they install over published release APKs in place.
Without the secrets the build falls back to the debug key and prints a warning.

## Roadmap

| Milestone | Status |
|---|---|
| 0.1–0.4 | Model, jog/timeline, decode/scrub, trim/reorder, audio/SRT import, subtitles, mixdown + AAC, transforms, settings, zoom, frame nudge, rate modifiers — done |
| 0.5–0.9 | Crossfade, dip/wipe, PiP/overlay, mobile canvas presets, export presets, proxies — done |
| 0.10–0.13 | Slide/dip-white, transition audio, foreground/background export, stable signing — done |
| 0.14–0.17 | Capability-gated WebM, cancellation, GIF, HDR detection — done |
| 0.18–0.20 | Adaptive icon, safe-area guides, fps presets, proxy LRU — done |
| 1.0 | Local-first feature set and release documentation — done |
| 1.1 | HDR PQ/HLG/BT.2020 tone mapping in preview/export — done |
| 1.2 | WebM/VP8+Opus export, 10-bit AV1 HDR10 verification — done |
| 1.3 | Bounded encoder backpressure; frame-by-frame export without wall-clock pacing — done |
| 1.3.1 | Overall drain deadlines, cancellation checks, pure drain-policy tests and post-mux frame/timestamp validation — done |
| 1.4 | Timeline thumbnails; PCM preroll/multichannel fixes; audio encoder cancellation/deadlines; no silent audio fallback; GIF 10 fps timing; V2 overlap guard; WebM audio gating — done |
| 1.4.1 | Extracted tested PCM frame reader and export ownership gate; transition handle/rebind verification — done |
| 1.5.0 | Project browser and lifecycle actions; reusable native export textures; comprehensive drain deadlines; audio cancellation; thumbnail temp-file isolation; GIF frame-count validation; MP4/WebM overlay pixel tests — done |
| Future | HEVC Main10 HDR10 verification, 60 fps encoder path, real waveform cache, device lab, Play listing |

## Known risks

- Device codec quirks and MediaCodec buffer starvation.
- 4K/HDR decode limits and thermal throttling.
- VFR and rotation metadata producing A/V drift.
- Long exports needing foreground-service lifecycle care.
- Scope creep from "editor" into "NLE suite"; the milestone table is the guard.

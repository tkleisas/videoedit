# Architecture

Status: **1.1**. The Compose shell, timeline model, jog interaction, native
EGL/GLES preview, persistence, SAF import, trim, render plans, hardware decode,
audio mixdown, transitions, PiP/overlay, HDR tone mapping and MP4/WebM/GIF
export are in place and verified on physical phones and tablets. Opus/WebM
audio, a wider device lab and the Play Store listing remain future work.

## Product decisions

| Area | Decision |
|---|---|
| Platform | Android phones and tablets, minSdk 29, targetSdk 36, arm64-v8a first |
| UI | Jetpack Compose, adaptive landscape/portrait and tablet layouts |
| Preview | Native C++ GL compositor (`SurfaceView` → EGL → GLES 3.0), not a player trick |
| Export | Same render graph as preview, encoded through MediaCodec; MP4/H.264/HEVC/AAC or WebM/VP9 (silent, encoder-dependent) |
| First scope | Base V1 + optional PiP V2, one audio track, cuts, trim, split, transitions, burn-in subtitles |
| Time | Integer microseconds + rational frame rate; no float seconds for edits |
| Media access | Photo Picker + MediaStore browsing + persistable SAF URIs |
| Native toolchain | C++20, NDK 27.2, CMake; 16 KB page-size compatible |
| License | GPL-3.0-only |
| Versioning | SemVer from annotated git tags (`vMAJOR.MINOR.PATCH`) |
| Tests | TDD for pure logic, seeded property tests, native host tests, device/golden tests |

## Principles

1. **One render graph for preview and export.** The preview must be WYSIWYG.
   A separate "export-only" compositor is how A/V sync and transition bugs are
   born.
2. **Kotlin owns intent, C++ owns pixels.** The project model, undo, hit
   testing, permissions and UI live in Kotlin. Decode, compositing, audio
   mixing, subtitle rasterisation and encoding live in native code. JNI is a
   thin, versioned boundary.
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
│  PreviewPanel ── SurfaceView ── JNI ──► engine/              │
└──────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────▼────────────────────────────────┐
│ engine/ C++20                                                │
│  Engine: lifecycle, render thread, transport atomics         │
│  EglCore: EGL display/context/surface                        │
│  RenderGraph: which clips contribute to frame t              │
│  DecoderPool: MediaCodec/FFmpeg sources → external textures  │
│  Compositor: track passes, transforms, transitions           │
│  AudioMixer: PCM sources → 48 kHz float mix → Oboe           │
│  ExportSession: same graph → encoder surface → muxer          │
└──────────────────────────────────────────────────────────────┘
```

## Modules

```
:app      Compose UI, state holders, MediaStore/SAF adapters, permissions
:domain   Pure Kotlin: project model, time, timeline ops, jog math, undo
:engine   JNI wrapper + C++ renderer/audio/export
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
  layers and keeps the base track on the transition path.
- `Clip` stores `sourceIn`, `sourceOut`, timeline `start`, speed, volume,
  fades and a transform. `duration` and `end` are derived.
- `Transition` references two adjacent clips and consumes handles. Render-plan
  validation rejects missing handles or overlapping clips.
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
  Preview uses the same gains from the render plan. The mixdown is capped at
  10 minutes until the streaming path lands. Clip speed != 1 is not pitch/time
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
- **Settings:** device preferences (full screen, keep screen on, haptics) are
  stored outside the project and does not participate in undo.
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
  schema version + migration on load. Autosave on pause and after a debounced
  idle period. Missing media produces a relink flow, not a crash.

## Native engine decomposition

The current scaffold contains `Engine`, `EglCore`, `GlCompositor` and the pure
`core/Timebase.h`. The target decomposition is deliberately granular:

| Class | Responsibility | Must not |
|---|---|---|
| `Engine` | render thread, surface lifecycle, transport atomics | decode, mix, mux |
| `RenderGraph` | resolve tracks/clips/transitions at time `t` | own GL or codecs |
| `FrameScheduler` | decode-ahead and present deadlines | touch UI state |
| `MediaSource` | fd/SAF/FFmpeg/MediaExtractor abstraction | know about tracks |
| `DecoderPool` | bounded MediaCodec decoders, async output | composite |
| `TexturePool` | OES textures + release fences | decode |
| `Compositor` | clear, viewport, layer order, output | decide edit semantics |
| `ClipPass` | transform/opacity/colour conversion for one clip | schedule decoders |
| `TransitionPass` | crossfade/dip/wipe shaders | own clips |
| `AudioMixer` | 48 kHz float mix, fades, resample | open Oboe |
| `AudioSink` | Oboe stream + clock | decode files |
| `ExportSession` | offline graph iteration, A/V pacing | share preview surfaces |
| `EncoderSink` | MediaCodec encoder input surface + muxer | composite |
| `SubtitleRasterizer` | SRT/VTT → atlas/bitmap, libass later | own timeline |
| `EglCore` | EGL objects only | render |

**Threading:** one render thread with the EGL context; a decoder thread (or
async MediaCodec callback) per active source; one audio thread; JNI methods
only publish atomics/command structs. Surface changes are owned by the render
thread. No Kotlin lock is held while native work runs.

**Scrubbing:** frame-accurate path decodes from the nearest keyframe into a
small forward cache, then presents the requested frame. Editing proxies
(540p/720p, short GOP, CFR) keep this responsive on 4K sources; export always
reads originals.

**Export:** the same graph renders at project fps into a MediaCodec encoder
input surface. `eglPresentationTimeANDROID` sets PTS. Audio is mixed offline in
blocks and encoded to AAC. FFmpeg is the mux/format fallback, not the primary
codec path. The first export target is MP4/H.264/AAC; HEVC, WebM and GIF come
later.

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
- **Playing:** Kotlin owns the transport clock for the first cut
  (`PlaybackClock`), pushes playhead updates, and the engine schedules frames.
  Audio becomes the clock when the mixer lands; video follows audio PTS.
- **Export:** Kotlin owns the MediaCodec H.264/HEVC encoder and MediaMuxer;
  `ExportSession` owns a private EGL context and renders `RenderGraph` frames
  into the encoder input surface with EGL presentation timestamps. Audio is
  mixed/encoded in Kotlin and muxed as AAC. `ExportController` owns the
  application-scoped job and progress state, while `ExportService` runs as a
  `mediaProcessing` (or `dataSync` below API 34) foreground service with an
  ongoing notification, so export survives backgrounding and activity
  recreation. The notification and the on-screen banner expose Cancel, which
  cancels the coroutine; `VideoExporter` checks for cancellation each frame and
  deletes its temp file in `finally`. Export is real-time paced to avoid
  encoder-surface BufferQueue drops; backpressure pacing is next. Progress is
  reported as rendered frames / total frames.
- **Frame rate:** export can resample to project, 24, 25 or 30 fps.
  `ExportPlan` drives output PTS; `VideoSource::renderFrameAt` reuses the
  current texture when the target is already covered, which avoids waiting for
  a new source frame when output fps exceeds source fps. 60 fps is not exposed
  because the encoder input surface drops frames above 30 on the test phone.
- **Containers:** MP4 carries H.264/HEVC video plus AAC-LC audio. WebM uses
  `MediaMuxer`'s WebM output and VP9 video; it is silent in this build because
  Opus encoding is not wired yet. `ExportCapabilities` probes
  `MediaCodec.createEncoderByType("video/x-vp9")` and the export dialog disables
  WebM when the device has no encoder (the RMX3760 test phone does not).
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
  with a transparent region outside the source. Transition kind and duration
  are selected in the TR dialog. Outside a transition the same two decoders
  render V1 + V2 overlay; an active transition temporarily owns both layers, so
  V2 is hidden for its duration.

## Media access and gotchas

- **Library:** MediaStore browse (`READ_MEDIA_VIDEO`, Android 14 selected-media
  permission) and the system Photo Picker. No `MANAGE_EXTERNAL_STORAGE`.
  Audio import through SAF with persistable permission.
- **FDs:** SAF URIs are opened in Kotlin and detached FDs are passed to native.
  Native owns and closes its duplicate. Never pass a path that only exists in
  another app's sandbox.
- **Rotation:** honour the MP4 rotation matrix for thumbnails, proxy generation,
  preview and export.
- **VFR:** phone captures are often variable frame rate. Normalise to the
  project CFR on the editing path; preserve original timing for export where
  possible.
- **HDR/10-bit:** the importer reads `KEY_COLOR_TRANSFER` and
  `KEY_COLOR_STANDARD` into `HdrKind` (`PQ`, `HLG`, `BT2020`). Old projects
  with only `isHdr=true` are treated as PQ. Every video layer carries its HDR
  kind through preview and export. The fragment shader applies the PQ EOTF
  (100-nit Reinhard reference), HLG inverse OETF + 1.2 OOTF, or BT.2020 SDR
  transfer, converts BT.2020→BT.709 in linear light and writes sRGB. Verified
  with 8-bit HLG/PQ clips on the RMX3760; its decoder list exposes only HEVC
  Main/MainStill, so true 10-bit HDR10 is unverified. A heavier colour-managed
  tone map remains future work.
- **Proxies:** Media3 Transformer generates a 720p H.264/AAC proxy after
  importing a source whose long side exceeds 1280 px. The proxy path is stored
  on `MediaRef.proxyUri`; preview prefers it, export always reads the original.
  Files live in `cacheDir/proxies`, keyed by SHA-256 of the URI.
  `ProxyCache.evictionPlan` is a pure LRU-by-mtime policy (oldest first) and
  `evict` deletes down to a 512 MB budget after generation and on app start.
  Missing proxies fall back to originals; export always reads originals.
- **Thumbnails/waveforms:** generated at import into bounded caches; never
  decode full-resolution frames on the UI thread.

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
- App: pure state math (`PlaybackClock`, `TimelineWindow`), Compose UI tests,
  layout screenshots once the screens stabilise.
- Native: host CTest for `core/`; instrumented tests for EGL/MediaCodec/JNI;
  golden-frame comparisons with a tolerance; `ffprobe` validation of exports.
- CI: unit tests, lint, debug build, native host tests. Release: same gates +
  signed APK/AAB on `v*.*.*` tags.

## Versioning and release

`scripts/version.sh` is the single source of truth:

- Exact tag `v1.2.3` → version name `1.2.3`, code `10203000` plus commit offset.
- Commits after a tag → `1.2.3+N.gHASH` build metadata.
- No git → `VERSION` fallback (`0.1.0`).
- VersionCode = `major*10,000,000 + minor*100,000 + patch*1,000 + commits`
  (commits capped at 999).

Create a release with:

```bash
git tag -a v0.1.0 -m "VideoEdit 0.1.0"
git push origin v0.1.0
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

| Milestone | Contents |
|---|---|
| 0.1 | Scaffold, model, jog, timeline, native EGL test pattern, CI/CD, tests |
| 0.2 | Import + metadata, persistence, trim gestures, render plan, native decode/scrub (verified on device) |
| 0.3 | Clip reorder, audio/SRT import, subtitle editor+burn-in, video-only export, settings, zoom, frame nudge, rate modifiers, transforms (done); audio playback/mix, proxies, transitions next |
| 0.4 | Audio track, waveform, preview layers, mixdown + AAC mux (done; A/V drift correction next) |
| 0.5 | Crossfade transitions, overlay/PiP (done), wipe/slide shaders |
| 0.7 | Export canvas presets, dip-to-black, exported aspect presets, wipes (done); PiP/overlays (done), slide, WebM/GIF, HDR |
| 0.10 | PiP/overlay track and V2 lane, slide transitions, dip-to-white (done); WebM/GIF, HDR, stable signing |
| 0.11 | Transition-aware audio fades shared by preview and export (done) |
| 0.12 | App-scoped export controller and media-processing foreground service (done) |
| 0.13 | Stable release signing via GitHub secrets (done) |
| 0.14 | WebM/VP9 container where an encoder exists, capability-gated (done) |
| 0.15 | In-app and notification export cancellation (done) |
| 0.16 | GIF export through the native graph (done) |
| 0.17 | HDR source detection and SDR warning (done) |
| 0.18 | Adaptive launcher icon and preview safe-area guides (done) |
| 0.19 | Export fps presets (project/24/25/30) with texture reuse (done) |
| 0.20 | Proxy cache LRU eviction (done); tone mapping, performance/device matrix, 1.0 |
| 1.0 | Local-first feature set, export presets/containers, foreground export, GIF, signing and polish (done) |
| 1.1 | HDR PQ/HLG/BT.2020 detection and SDR tone mapping (done); Opus/WebM audio, device lab and Play listing remain |

## Known risks

- Device codec quirks and MediaCodec buffer starvation.
- 4K/HDR decode limits and thermal throttling.
- VFR and rotation metadata producing A/V drift.
- Long exports needing foreground-service lifecycle care.
- Scope creep from "editor" into "NLE suite"; the milestone table is the guard.

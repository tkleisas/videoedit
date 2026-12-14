# 0004: Render-path and audio refinements after 1.1

Date: 2026-12-13
Status: Partially superseded by ADRs 0005 (WebM audio) and 0006 (backpressure)

## Context

ADR 0002 selected a C++ MediaCodec/FFmpeg + Oboe renderer with a
`SurfaceView` preview. The shipped 1.1 implementation reached the same goals
(single WYSIWYG graph, jog-accurate preview, native GL compositing) but made
different implementation choices after device testing.

## Decision

- Preview uses a `TextureView` inside Compose, not `SurfaceView`, to avoid
  hole-punching and clipping issues across phone/tablet layouts.
- The native renderer uses MediaCodec only. FFmpeg/libass are not linked in the
  1.x builds; subtitles are rasterized in Kotlin and uploaded as GL textures.
- Preview audio is OS-mixed MediaPlayer layers. Export audio is a Kotlin PCM
  mixdown → WAV → AAC-LC path capped at 10 minutes. Oboe is not used.
- MP4 is the fully verified container. WebM/VP9 is capability-gated and silent
  until an Opus path lands. GIF uses an ImageReader plus the pure Kotlin LZW
  encoder.
- HDR PQ/HLG/BT.2020 is tone-mapped per layer in the native shader; true
  10-bit HDR10 still depends on a Main10-capable device.
- Export is app-scoped (`ExportController`) and foreground-serviced so it
  survives backgrounding; the encoder path remains real-time paced.

## Consequences

- The single-render-graph principle holds without FFmpeg/Oboe dependencies.
- Audio/export muxing is Kotlin-owned and easier to test than a native mixer,
  at the cost of a whole-file mixdown and no audio-clock preview yet.
- Device codec limits (no Main10/VP9 encoder on the RMX3760) remain explicit
  capability gates rather than hidden failures.
- A future ADR can reintroduce FFmpeg/libass or Oboe if the product needs them.

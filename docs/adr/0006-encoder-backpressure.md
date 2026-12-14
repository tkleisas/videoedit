# 0006: Bounded encoder backpressure for export

Date: 2026-12-14
Status: Partially superseded by ADR 0007 (deadlines, cancellation, validation)

## Context

The export loop was always frame-driven, but the native session slept to
wall-clock PTS because submitting frames faster than MediaCodec consumed them
dropped frames on the encoder input surface. Naively disabling pacing produced
252/360 frames at 30 fps.

## Decision

- Disable native real-time pacing for MP4/WebM export.
- After rendering each frame, drain until the encoder emits an output buffer,
  with a 200 ms safety timeout. Encoder output is the backpressure signal for
  the surface-input path.
- GIF keeps the same no-pacing offscreen ImageReader path.

## Consequences

- 1080p H.264: 18 s timeline / 540 frames exported in 24 s including audio
  mixdown, with 540/540 frames present.
- WebM/VP8+Opus: 540/540 frames in 30 s (VP8 software encoding is slower than
  the hardware H.264 encoder).
- Export duration is now encoder-bound; slow software codecs take longer than
  real time. A timeout only exists to avoid deadlock, not to pace output.
- 60 fps remains unavailable because the tested encoder path still drops at
  that rate.

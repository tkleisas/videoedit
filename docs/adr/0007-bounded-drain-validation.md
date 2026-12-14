# 0007: Bounded drain policy and post-mux validation

Date: 2026-12-14
Status: Accepted

## Context

ADR 0006 replaced wall-clock pacing with an encoder-output wait, but the wait
was per-dequeue (200 ms) and returned on `INFO_TRY_AGAIN_LATER`, allowing the
exporter to run ahead after a slow encoder. The EOS path had no overall
deadline or cancellation check, and frame drops could still be published.

## Decision

- Extract `EncoderDrainPolicy`, a pure state machine driven by injected
  monotonic time:
  - non-config, non-empty output satisfies a normal wait;
  - empty/codec-config buffers continue waiting;
  - one format change is accepted, a second fails;
  - `INFO_TRY_AGAIN_LATER` before the deadline continues, at/after the deadline
    fails with an “Encoder stalled” error;
  - EOS output finishes; EOS without an EOS buffer fails at the EOS deadline.
- Use a 5 s overall deadline per output wait and 30 s for EOS draining.
- Check coroutine cancellation on every drain iteration.
- After muxing, re-open the temp file, select the video track, count samples,
  and reject non-monotonic timestamps or a frame-count mismatch.

## Consequences

- A slow or stalled encoder fails loudly instead of silently producing a short
  video.
- `EncoderDrainPolicyTest` covers normal, empty/config, timeout, EOS, format
  change and deadline behavior deterministically.
- Device verification: 1080p H.264 and WebM VP8 exports both re-read as
  540/540 frames with monotonic timestamps.

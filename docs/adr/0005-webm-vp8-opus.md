# 0005: WebM export uses VP8 + Opus

Date: 2026-12-14
Status: Accepted

## Context

ADR 0004 shipped capability-gated WebM/VP9 without audio. Device testing found
that the apparent VP9 gap was caused by nonstandard MIME strings
(`video/x-vp9` instead of `video/x-vnd.on2.vp9`). The tablet exposes software
VP8 and Opus encoders, and the Android WebM muxer accepts both.

## Decision

- WebM video uses VP8 (`video/x-vnd.on2.vp8`), the broadly available encoder.
- Audio uses Opus (`audio/opus`) at 48 kHz stereo, encoded by `OpusEncoder`.
- `ExportCapabilities.supportsWebm` requires both encoders; otherwise the
  format is disabled in the dialog.
- MP4 remains the default and most portable container.

## Consequences

- WebM carries video + audible 48 kHz audio on TB361FU; verified with ffprobe
  (`vp8`, `opus`, 1280×720, 30 fps, 21.04 s).
- Devices without VP8/Opus encoders still get MP4 and GIF.
- The earlier "WebM is silent" limitation is removed.

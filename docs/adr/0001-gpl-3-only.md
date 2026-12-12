# 0001: GPL-3.0-only license

Date: 2026-12-12
Status: Accepted

## Context

The editor wants to bundle FFmpeg, reuse the author's existing GPL-3.0-only
Android jog/engine work (Scratch, Michanisma), and stay free software. FFmpeg's
GPL components (x264/x265) force a GPL-compatible combined work. Apache-2.0
would require an LGPL-only FFmpeg build, dynamic linking, and no x264/x265.

## Decision

The project is GPL-3.0-only. FFmpeg may be built with `--enable-gpl` when
needed. Source, build scripts and third-party notices are published. Play
Store distribution is allowed provided the corresponding source is available.

## Consequences

- Scratch/Michanisma code can be reused directly.
- Export can use x264/x265 when hardware encoders are unsuitable.
- The app cannot be relicensed to a permissive license without replacing the
  GPL FFmpeg components and the reused GPL code.
- H.264/HEVC patent licensing remains a separate concern; prefer device
  MediaCodec encoders where practical.

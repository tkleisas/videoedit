# 0002: Native GL compositor as the single render path

Date: 2026-12-12
Status: Partially superseded by ADR 0004 (render path implementation details)

## Context

A video editor needs frame-accurate scrubbing, real transitions, overlays and
subtitles. Media3/ExoPlayer preview can approximate these but cannot composite
multiple tracks or guarantee WYSIWYG export. A separate export renderer would
duplicate behaviour and drift.

## Decision

Build a C++20 GLES 3.0 compositor fed by MediaCodec/FFmpeg decoders, with Oboe
for audio. Preview renders into an Android `SurfaceView`; export renders the
same graph into a MediaCodec encoder input surface. Media3 is not the preview
engine. FFmpeg supplies demux/mux, format fallbacks and subtitle rasterisation
(libass), not the primary codec path.

## Consequences

- Frame-accurate jog, transitions, transforms and burn-in share one graph.
- The renderer is the largest engineering investment; it must be decomposed
  into small collaborators (graph, decoders, textures, passes, mixer, encoder).
- Device codec/EGL quirks are now our responsibility and need device tests.
- Editing proxies are required for 4K sources.
- Export can run offline deterministically with the same visuals as preview.

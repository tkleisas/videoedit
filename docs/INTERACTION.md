# Interaction and editing decisions

This document records the interaction decisions that are implemented, plus
explicit future directions, so UI, tests and documentation stay aligned.

## 1. Settings dialog (implemented)

A gear button in the header opens a modal **Settings** dialog. Settings are
device preferences, not project data, and are persisted in a small
`EditorSettings` store; changing them never enters the project undo stack.

Implemented options:

| Section | Option | Default |
|---|---|---|
| Display | Full screen (hide system bars) | off |
| Display | Keep screen on while editing/exporting | on |
| Display | Show 90% safe-area guides in preview | off |
| Controls | Jog haptics | on |

Hold-to-boost, fine-mode locking, timeline zoom, ruler units and the export
preset dialog are direct controls, not persisted settings. Snap-to-cut,
configurable default zoom, selectable ruler units and a one-time real-time
export warning remain future options.

Full screen is applied through `WindowInsetsControllerCompat` and persisted; it
must not affect the project canvas or export orientation.

## 2. Moving clips: ripple reorder vs free nudge

There are two distinct operations, intentionally kept separate:

### Ripple reorder, magnetic (implemented)

- Trigger: header **◀ MOVE / MOVE ▶** buttons. Drag reordering is future work.
- The clip changes slot; starts are recomputed contiguously from zero.
- Source ranges are preserved; transitions that no longer touch are dropped.
- One undo snapshot per move.
- This is implemented today (`reorderClipBy`).

### Free frame nudge, gaps (implemented for MOVE jog mode)

- Trigger: **MOVE jog mode** ring rotation. Arrow keys / a nudge pad are future
  work.
- The clip's `start` moves by frames; gaps before/after are preserved.
- Clamped to `[previous.end, next.start - duration]`; cannot overlap.
- Moving right can create a gap; moving left can close one, but never past a
  neighbour.
- One gesture = one undo snapshot; a single detent is a single edit.
- A "nudge" is 1 frame by default; velocity can scale it. Multipliers apply
  (below).
- Transitions attached to a moved clip are removed if adjacency breaks.
- A future **RIPPLE** toggle can make frame nudges shift following clips; it is
  not part of the first pass.

This means the ring has two movement semantics depending on context:
**MOVE mode = free frames; header arrows = magnetic slots.**

## 3. Jog rate modifiers (implemented; unit-tested)

Three hold-to-boost buttons sit under the jog: **×10**, **×100**, **×1000**.

- Press and hold a modifier while rotating; release returns to ×1.
- Only one modifier is active at a time.
- The active rate is shown on the jog hub and as a lit modifier chip.
- Rapid rotation continues to accelerate via detent velocity:
  base units per detent are 1 (slow), 3 (medium), 10 (fast), then multiplied by
  the held rate.
- Fine mode (ring hold toggles/latches it) overrides the multiplier and
  velocity: exactly 1 unit per detent for precision.
- Applies to SCRUB, TRIM and free MOVE. ZOOM uses its own multiplicative step
  and ignores the ×1000 modifier to avoid jumping to max instantly.
- Haptics fire per detent, not per unit, and are capped to avoid buzzing during
  fast spins.
- All results are clamped to the timeline/parameter bounds.

## 4. Timeline zoom (implemented with −/+, pinch and ZOOM mode)

Zoom already exists in state (`zoom`, 1×–12×) and the `ZOOM` jog mode. It needs
visible, direct controls:

- Pinch-to-zoom on the timeline, anchored at the playhead.
- **− / +** buttons in the timeline header; long-press repeats.
- `1×` shows the full project; up to `12×`.
- The visible window follows the playhead; no independent scroll in the first
  pass (a minimap/pan comes later).
- Zoom is UI state only: not persisted in the project and not undoable.
- The ZOOM jog mode remains for hardware-like operation.
- Ruler step and clip labels adapt to the visible duration.

## 5. Clip transforms (implemented)

Add a **Transform** inspector for the selected clip:

- Scale: 25%–400%, default 100%.
- Rotation: −180°…180°, with −90°, 0°, +90° snap buttons, default 0°.
- Position X/Y: −100%…+100% of the canvas, default centered.
- Reset action.
- Values map to the existing normalized `Transform` model.
- The native compositor applies the layer matrix in preview and export; the
  source remains fitted first, then transformed.
- Slider changes preview live; undo records one item when the interaction ends.
- Multi-layer/transition compositing applies each layer's transform and HDR
  tone map independently in preview and export.

## 5b. Overlay / PiP (implemented)

- **IMPORT → Overlay / PiP clip** creates V2 on demand and places the clip at
  the playhead, above V1.
- The default transform is 35% scale in the lower-right quadrant; the normal
  transform inspector changes scale, rotation and position.
- V2 clips use the same trim, split, nudge and delete operations as V1. The
  timeline shows a V2 lane below V1.
- Preview and export composite V1 then V2. During a V1 transition the two
  decoders are reserved for the blend, so V2 is hidden for that duration.
- Transitions stay on the main video track; the TR action reports this when an
  overlay clip is selected.

## 5c. Transitions (crossfade, dip, wipe implemented)

- Select a clip that touches its next clip and tap **TR** to add a 0.5 s
  crossfade centred on the cut.
- The native compositor blends two sources; preview uses two decoders and the
  export session promotes the incoming source at the cut.
- Timeline cuts with a transition show an amber diamond marker.
- The TR dialog selects crossfade, dip-to-black/white, wipe-left/right or
  slide-left/right and 0.3/0.5/1.0 s duration.
- Dips clear to black or white; wipes discard on a moving boundary; slides move
  the incoming layer across the outgoing one.
- Audio follows the transition: the outgoing clip fades out before the cut and
  the incoming clip fades in after it. Preview and export use the same gain
  envelope.

## 5d. HDR sources (implemented)

- Import detects PQ, HLG or BT.2020 and tags the clip **HDR**.
- Preview, MP4/WebM and GIF tone-map each HDR layer to SDR independently;
  overlays/transitions keep per-layer HDR handling.
- 8-bit HLG/PQ is verified on the phone; true 10-bit AV1 HDR10 is verified on
  the tablet. HEVC Main10 is unavailable on both current devices.

## 6. Subtitles

- **Write in-app:** CC button opens the subtitle editor; add at playhead,
  edit text, nudge timing, choose size/colour/background, delete.
- SRT import remains (OpenDocument).
- Preview overlay updates on save.
- Export burn-in rasterizes the active cue to a canvas bitmap, uploads it as a
  GL texture and composites it over the encoded frame. Verified on-device.
- Overlapping cues are allowed and preview shows all active cues; export burns
  the first active cue for now.
- A cue list with overlap warnings and SRT export comes later.

## 7. Export lifecycle (implemented)

- Export runs in an application-scoped controller, not a composable scope.
- A media-processing foreground service shows an ongoing progress notification
  and keeps the process alive; below API 34 it uses the dataSync type.
- Backgrounding the editor or recreating the activity does not cancel an
  export. Starting a second export while one is running is ignored.
- Android 13+ asks for notification permission when the export dialog opens;
  denying it does not block the export itself.
- The export dialog offers MP4, GIF, and — when the device exposes both VP8 and
  Opus encoders — WebM with 48 kHz stereo audio. GIF is capped at 480 px/10 fps
  /15 s. WebM is disabled with an explanation when unsupported.
- MP4/WebM frame-rate presets are project, 24, 25 or 30 fps. 60 fps is omitted
  because the encoder surface drops frames on the test phone.
- Export is frame-by-frame and waits for encoder output as backpressure; it is
  no longer wall-clock paced. Drain waits have overall frame/EOS deadlines,
  check cancellation, and fail explicitly on stalls. After muxing the video
  track is re-read to reject dropped or out-of-order frames; MP4 and WebM both
  validated 540/540 on tablet.
- Cancel is available from the progress notification and the status banner.
  Cancelling stops the render loop, tears down the encoder, removes the temp
  file, and stops the foreground service. The empty destination document is
  left for the user to delete.

## 8. Future interaction work

1. Drag reordering and snap-to-cut/playhead.
2. Subtitle cue list with overlap warnings and SRT export.
3. Media relink flow and a real waveform cache (video thumbnails are done).
4. HEVC Main10 HDR10 verification and a wider device matrix.
5. Play Store listing and a faster-than-real-time export path.

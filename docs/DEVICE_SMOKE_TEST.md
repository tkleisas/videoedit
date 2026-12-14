# Device smoke test

Run this on a physical device after renderer or media changes. Record the
device, OS, clip and observed result in the PR.

## Current development verification (v1.5.0, TB361FU)

| Field | Value |
|---|---|
| Device | TB361FU tablet, Android 16, 2560×1600 |
| Build | debug arm64-v8a, version 1.5.0 |
| Project creation | **Projects → New Project** created an empty 9:16, 24 fps project without overwriting the demo |
| Project revisit | opened the demo and returned to the test project through **Projects → Open**; restart restored the remaining active project |
| Rename/duplicate | active project renamed successfully; duplicate received an independent UUID and appeared newest-first |
| Delete/fallback | deleted both generated test projects with confirmation; deleting the active project opened the next remaining project; demo restored |
| Native overlay lifecycle | `ExportOverlayTest`: MP4 and WebM passed; V2 spans the V1 transition and decoded blue overlay pixels are asserted before and after it |
| Export hardening | all drain events enforce deadlines; audio cancellation propagates; thumbnail temp files are unique and excluded from eviction; GIF validates encoded frame count |
| Automated checks | 188 JVM tests, 7 native host tests, Android lint and debug APK build pass |

## Latest signed release verification (v1.4.1, TB361FU + RMX3760)

| Field | Value |
|---|---|
| Devices | TB361FU tablet (Android 16, 2560×1600); RMX3760 phone (Android 15) |
| Version | `versionName=1.4.1` |
| Install | signed release APK installed over the previous stable release |
| Signer | `CN=VideoEdit, OU=Release, O=tkleisas, C=GR` |
| Thumbnails | imported video generated a 5.4 KB 256 px JPEG in `cache/thumbnails`; timeline draws it at the clip's right edge |
| V2 across transition | overlay 2-6 s spanning the 4 s cut remained visible at 3.4 s and 4.4 s (top-left PiP); transition-key rebind verified |
| PCM/gate tests | `PcmFrameTest` (3) and `ExportGateTest` (2) pass in the 178-test JVM suite |
| v1.4.1 export | 8 s transition/overlay project → 720p H.264 + AAC 48 kHz, 240 frames, post-mux validation reports 240/240 |
| Fast export | TB361FU: 18 s/540-frame project → 1080p H.264, 540/540 frames, ~29 s including mixdown |
| Validation | post-mux re-read reports 540 frames and monotonic timestamps for both MP4 and WebM |
| WebM | TB361FU: VP8 1280×720/30 fps + Opus 48 kHz stereo, 540/540 frames, 30 s |
| HDR | True 10-bit AV1 HDR10 (PQ/BT.2020) decoded and tone-mapped on TB361FU; 8-bit HLG/PQ on RMX3760 |
| Decode limit | HEVC profiles Main/MainStill only on both devices; no HEVC Main10 |
| Other | GIF, 24 fps, background export, cancellation, PiP, slide/dip, adaptive icon and safe-area guides verified |

## Cumulative device checks

Earlier rows were verified on TB361FU (tablet, Android 16) and/or RMX3760
(phone, Android 15). Builds range from debug milestones through the v1.1.0
release.

| Field | Value |
|---|---|
| Devices | RMX3760 phone (Android 15); TB361FU tablet (Android 16) |
| Builds | debug milestones through the signed v1.1.0 release |
| Clip | 1280×720 H.264 + AAC, 30 fps, 6 s, generated with FFmpeg; HDR HLG/PQ variants |
| Import | SAF `OpenDocument` → persistent URI → metadata |
| Decode | MediaCodec → SurfaceTexture → GL external texture |
| Scrub | tap 13.5 s showed source frame 1.5 s; trim changed clip 6.0 s → 3.8 s |
| Playback | playhead advanced 13.5 s → 16.7 s, decoded source frame advanced |
| Persistence | force-stop/relaunch restored the trimmed 3.8 s clip |
| Preview | test pattern and decoded frame both render; labels update |
| Export | H.264 1920×1080 30 fps, 475 frames, 15.833 s, 4.4 MB |
| Export verification | `ffprobe`: `avg_frame_rate=30/1`, `nb_read_frames=475`; sampled frame matches source time |
| Reorder | selected imported clip moved from slot 2 to slot 1; starts stayed contiguous; status showed **Clip moved** |
| Audio import | 8 s MP3 appended to A1 at 12 s with schematic waveform lane |
| Subtitle import | two-cue SRT replaced S1; cue text overlaid the preview at 1 s |
| Subtitle editor | added a cue at the playhead, edited text to **New subtitleHello**, saved; overlay updated on close |
| Subtitle burn-in | exported frame at 1.2 s contains **Imported subtitle line one**; 8 s frame is clean |
| Phone layout | RMX3760, 720×1600/landscape, Android 15: compact controls fit after removing the redundant mode row |
| Settings | full-screen toggle hid system bars and persisted; keep-screen-on and haptics toggles present |
| Zoom | header + reached 3.4×; ruler changed to 0.5 s increments; tap/drag seek still worked |
| Free nudge | MOVE jog mode moved the last clip +1 frame and showed **Moved +1f** |
| Transform | set scale 150%, rotation 86°, Y −70%; preview rotated/offset immediately |
| Transform export | 18 s 540-frame H.264 export; frame at 14 s shows the same rotated/scaled video |
| Audio preview | MediaPlayer layer created/prepared; started at the mapped source time |
| Audio export | MP4 has H.264 1920×1080/30 plus AAC 48 kHz stereo; mean -25.9 dB, max -16.2 dB |
| Transition preview | two decoders active at the cut; preview shows both source patterns blended |
| Transition export | 24 s MP4; frames at 18.0 and 18.2 s show the 50/50 and incoming-dominant blend |
| Export preset | 720p HEVC + AAC: 1280×720, 30 fps, 48 kHz stereo, 24.04 s |
| Proxy | 1080p import generated a 4.3 MB 1280×720 H.264/AAC proxy; preview decoder ran at 1280×720 |
| Dip transition | replaced the cut transition with DIP BLACK; preview is black at 18.0 s |
| Wipe transition | WIPE LEFT at 18.0 s shows a hard vertical boundary: incoming on the left, outgoing on the right |
| Mobile canvas | 9:16 720p export produced 720×1280 H.264/AAC, 32.04 s |
| PiP preview | RMX3760: imported a second clip to V2; preview shows it at 35% over the decoded V1 clip |
| PiP export | 720p MP4 at 13 s shows the V1 colour bars with the V2 test pattern composited on top, lower-right |
| Dip-to-white | preview at the midpoint is white with faint incoming/outgoing detail |
| Slide preview | SLIDE LEFT at the cut shows the incoming clip on the right, outgoing on the left |
| Slide export | 720p MP4 frame at 25.95 s shows the incoming test2 bars on the right with a clean seam |
| Transition audio | 720p export: 0.2 s RMS around the 18 s cut is about 3 dB below the steady clip; 26 s cut is about 4 dB below |
| Background export | started a 32 s export, pressed Home after 3 s; `dumpsys activity services` showed ExportService foreground with type `0x2000`; the 13.4 MB MP4 completed and probed at 32.04 s |
| WebM export | TB361FU: WebM 1280×720 VP8/30 fps + Opus 48 kHz stereo, 21.04 s; `ffprobe` reports matroska/webm with audible audio |
| Export cancel | started a 720p MP4 export, tapped CANCEL in the banner at 7%; status showed **Export cancelled**, the service stopped, and the destination stayed 0 bytes |
| GIF export | 12 s project → 854×480 GIF, 10 fps, 120 frames, 1.79 MB; `ffprobe` reports gif/10 fps and no LZW errors; frame at 3 s shows video plus burnt-in subtitle |
| HDR detection | generated 1280×720 HEVC PQ/BT.2020 clips; imported clip JSON has `isHdr=true`/`hdrKind`, and the timeline shows the **HDR** label |
| HDR tone map | 8-bit HLG gray (128 source) previews and exports at ~155; 8-bit PQ pattern previews/exports with mapped primaries; `hdrKind` reaches the shader in preview and export |
| HDR decode limits | both devices list HEVC profiles 1/4 only (Main/MainStill); true 10-bit verification uses AV1 (software decoder) instead |
| Branding/guides | adaptive icon shows the teal jog ring/amber play mark; Settings → Safe-area guides draws the 90% teal rectangle over the preview |
| Export fps | selected 24 fps on a 30 fps timeline: 1280×720, `avg_frame_rate=24/1`, 288 frames, 12.05 s |
| Release signing | v0.20.0 → v1.0.0 → v1.1.0 → v1.2.0 → v1.3.x → v1.4.x installed in place; v1.4.1 versionCode 10,401,000; signer `CN=VideoEdit, OU=Release, O=tkleisas, C=GR` |
| Backpressure | 1080p and WebM VP8 exports each validated 540/540 frames with monotonic timestamps |

## Procedure

1. Generate a clip:
   ```bash
   ffmpeg -y -f lavfi -i testsrc2=size=1280x720:rate=30 \
     -f lavfi -i sine=frequency=440:sample_rate=48000 -t 6 \
     -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac \
     /tmp/videoedit-test.mp4
   adb push /tmp/videoedit-test.mp4 /sdcard/Download/videoedit-test.mp4
   ```
2. Install and launch. For a release check, download the tag's APK and install it
   over the previous stable release; for debug work, use the debug APK.
   ```bash
   ./gradlew :app:assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   # or: adb install -r /tmp/videoedit-1.1.0-arm64-v8a.apk
   adb shell am start -n com.tkleisas.videoedit/.MainActivity
   ```
   Local debug builds can be signed with the release key via the
   `VIDEOEDIT_*` environment variables so they also install in place.
3. Tap **IMPORT**, choose the clip, wait for the clip to appear at the end of
   V1 and the preview badge to switch to **DECODE**.
4. Tap inside the clip; the source time in the burned-in test pattern must match
   the playhead offset. Tap **PLAY** and confirm the frame advances.
5. Drag within 18 dp of the clip edge; the clip duration must change and the
   preview must keep decoding. Undo/redo must restore the duration. Select a
   clip and use **MOVE ◀ / MOVE ▶** (or the MOVE jog mode); the clip must swap
   slots and starts must remain contiguous.
6. Force-stop and relaunch; the project, clip and trim must be restored.
7. Tap **EXPORT**, save the MP4, then verify:
   ```bash
   adb pull /sdcard/Download/<file>.mp4 /tmp/out.mp4
   ffprobe -v error -count_frames -select_streams v:0 \
     -show_entries stream=codec_name,width,height,avg_frame_rate,nb_read_frames \
     -of default=noprint_wrappers=1 /tmp/out.mp4
   ```
   Expected: the selected video codec, selected canvas width/height, selected
   output fps, duration rounded to the frame grid, and a 48 kHz stereo AAC
   track.
8. Tap **CC** in the timeline header, add a cue, edit the text, and save; the
   preview overlay must update. Export again and extract a frame inside the
   cue to verify burn-in.
9. Check `adb logcat -s VideoEditEngine VideoEditSource VideoEditGl VideoEditExport`
   for errors.

## Release-specific checks

1. **Background export:** start an export, press Home, confirm
   `dumpsys activity services com.tkleisas.videoedit` shows `ExportService`
   foreground, and the MP4 completes.
2. **Cancel:** tap **CANCEL** in the progress banner; status shows
   **Export cancelled**, the service stops, and the destination stays empty.
3. **GIF:** choose GIF, export, and verify with `ffprobe` (`codec_name=gif`,
   10 fps, no LZW errors) plus a sampled frame containing the expected video
   and subtitle.
4. **HDR:** import 8-bit HLG and PQ clips (Main profile). Preview and an
   exported frame must be tone-mapped, not black. A 10-bit Main10 file is only
   usable on a device whose codec list includes Main10.
5. **WebM:** the option is enabled only when VP8 video (`video/x-vnd.on2.vp8`)
   and Opus audio (`audio/opus`) encoders are available; otherwise the dialog
   explains the limitation and MP4 still works.
6. **FPS/canvas:** export 24 fps and a 9:16 canvas; `ffprobe` must report
   `avg_frame_rate=24/1` and the selected portrait dimensions.
7. **V2 export lifecycle:** run `./gradlew :app:connectedDebugAndroidTest`.
   `ExportOverlayTest` exports MP4 and WebM projects whose V2 clip spans the
   entire V1 transition, then decodes frames on both sides and asserts the
   overlay's blue pixels. Small source assets can be regenerated with
   `scripts/generate-export-test-assets.sh`.

## Known gaps

- Export is bounded by encoder output, not wall-clock time; software codecs can
  be slower than real time. 60 fps output is still not offered because that
  encoder path drops frames.
- HDR is tone-mapped to SDR. 10-bit AV1 HDR10 is verified; HEVC Main10 is absent
  on both current devices. VFR is sampled by project time, not normalized.
- WebM requires VP8 + Opus encoders; it is verified on TB361FU but the option is
  hidden where either encoder is missing.
- Audio mixdown is capped at 10 minutes; clip speed != 1 is not time-stretched.
- Missing media falls back to the test pattern; an explicit relink flow is not
  implemented.
- Magnetic reorder drops transitions whose clips stop touching; this is
  intentional, not silent corruption.

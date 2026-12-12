# Device smoke test

Run this on a physical device after renderer or media changes. Record the
device, OS, clip and observed result in the PR.

## Current verified result

| Field | Value |
|---|---|
| Device | TB361FU tablet, 2560×1600 |
| OS | Android 16 (API 36) |
| Build | debug, arm64-v8a |
| Clip | 1280×720 H.264 + AAC, 30 fps, 6 s, generated with FFmpeg |
| Import | SAF `OpenDocument` → persistent URI → metadata |
| Decode | MediaCodec → SurfaceTexture → GL external texture |
| Scrub | tap 13.5 s showed source frame 1.5 s; trim changed clip 6.0 s → 3.8 s |
| Playback | playhead advanced 13.5 s → 16.7 s, decoded source frame advanced |
| Persistence | force-stop/relaunch restored the trimmed 3.8 s clip |
| Preview | test pattern and decoded frame both render; labels update |

## Procedure

1. Generate a clip:
   ```bash
   ffmpeg -y -f lavfi -i testsrc2=size=1280x720:rate=30 \
     -f lavfi -i sine=frequency=440:sample_rate=48000 -t 6 \
     -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac \
     /tmp/videoedit-test.mp4
   adb push /tmp/videoedit-test.mp4 /sdcard/Download/videoedit-test.mp4
   ```
2. Install and launch:
   ```bash
   ./gradlew :app:assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   adb shell am start -n com.tkleisas.videoedit/.MainActivity
   ```
3. Tap **IMPORT**, choose the clip, wait for the clip to appear at the end of
   V1 and the preview badge to switch to **DECODE**.
4. Tap inside the clip; the source time in the burned-in test pattern must match
   the playhead offset. Tap **PLAY** and confirm the frame advances.
5. Drag within 18 dp of the clip edge; the clip duration must change and the
   preview must keep decoding. Undo/redo must restore the duration.
6. Force-stop and relaunch; the project, clip and trim must be restored.
7. Check `adb logcat -s VideoEditEngine VideoEditSource VideoEditGl` for errors.

## Known gaps

- No audio playback/mixing yet; video preview is silent.
- Rotation metadata affects aspect but the texture is not yet rotated in the
  compositor.
- HDR/10-bit and VFR sources are not normalized yet.
- Only the topmost video layer is previewed during a transition.

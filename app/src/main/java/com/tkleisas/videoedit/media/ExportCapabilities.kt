package com.tkleisas.videoedit.media

import android.media.MediaCodec

/**
 * Encoder availability differs per device. WebM uses VP9, which some
 * MediaTek/Android builds do not expose; the export UI disables the format
 * instead of failing after the user has picked a destination.
 */
object ExportCapabilities {

    val supportsVp9: Boolean by lazy {
        runCatching {
            MediaCodec.createEncoderByType(ExportFormat.WEBM.videoMime).release()
            true
        }.getOrDefault(false)
    }
}

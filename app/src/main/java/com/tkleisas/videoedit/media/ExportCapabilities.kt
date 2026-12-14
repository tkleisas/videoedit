package com.tkleisas.videoedit.media

import android.media.MediaCodec

/**
 * Encoder availability differs per device. WebM needs a VP8 video encoder and
 * an Opus audio encoder; the export UI disables the format instead of failing
 * after the user has picked a destination.
 */
object ExportCapabilities {

    val supportsWebm: Boolean by lazy {
        supportsEncoder(ExportFormat.WEBM.videoMime) &&
            supportsEncoder(android.media.MediaFormat.MIMETYPE_AUDIO_OPUS)
    }

    private fun supportsEncoder(mime: String): Boolean = runCatching {
        MediaCodec.createEncoderByType(mime).release()
        true
    }.getOrDefault(false)
}

package com.tkleisas.videoedit.media

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A detached read-only descriptor plus the region the extractor should read. */
data class OpenedMediaFd(
    val fd: Int,
    val offset: Long,
    val length: Long,
)

/**
 * Opens a SAF document for native demuxing. The returned fd is detached; the
 * caller transfers ownership to the engine, which closes it.
 */
class MediaFdOpener(private val context: Context) {

    suspend fun open(uri: Uri): OpenedMediaFd? = withContext(Dispatchers.IO) {
        val descriptor = context.contentResolver.openAssetFileDescriptor(uri, "r")
            ?: return@withContext null
        descriptor.use { asset ->
            val parcel = asset.parcelFileDescriptor
            val length = if (asset.length > 0L) asset.length else parcel.statSize
            if (length <= 0L) return@withContext null
            OpenedMediaFd(
                fd = parcel.detachFd(),
                offset = asset.startOffset.coerceAtLeast(0L),
                length = length,
            )
        }
    }
}

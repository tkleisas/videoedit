package com.tkleisas.videoedit.media

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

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
        if (uri.scheme == "file") {
            val path = uri.path ?: return@withContext null
            val file = File(path)
            if (!file.isFile) return@withContext null
            val descriptor = ParcelFileDescriptor.open(
                file,
                ParcelFileDescriptor.MODE_READ_ONLY,
            )
            return@withContext OpenedMediaFd(
                fd = descriptor.detachFd(),
                offset = 0L,
                length = file.length(),
            )
        }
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

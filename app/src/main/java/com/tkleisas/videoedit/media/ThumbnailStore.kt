package com.tkleisas.videoedit.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.tkleisas.videoedit.domain.MediaRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.roundToInt

internal object ThumbnailNaming {
    fun fileName(uri: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }.take(32) + ".jpg"
    }

    fun temporaryFile(directory: File, output: File): File =
        File.createTempFile("${output.name}.", ".tmp", directory)

    fun isCacheFile(file: File): Boolean = file.extension == "jpg"
}

/**
 * Bounded thumbnail cache used by timeline clip lanes. Thumbnails are generated
 * lazily on an IO thread from a representative frame and cached as JPEG.
 */
class ThumbnailStore(private val context: Context) {

    private val directory = File(context.cacheDir, "thumbnails")

    fun fileFor(uri: String): File = File(directory, ThumbnailNaming.fileName(uri))

    suspend fun ensure(media: MediaRef): File? = withContext(Dispatchers.IO) {
        if (!media.uri.startsWith("content://") && !media.uri.startsWith("file://")) {
            return@withContext null
        }
        val output = fileFor(media.uri)
        if (output.isFile && output.length() > 0L) return@withContext output

        val retriever = MediaMetadataRetriever()
        var temp: File? = null
        try {
            retriever.setDataSource(context, Uri.parse(media.uri))
            val sampleUs = minOf(
                media.duration.value / 4L,
                1_000_000L,
            ).coerceAtLeast(0L)
            val frame = retriever.getFrameAtTime(
                sampleUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
            ) ?: return@withContext null
            val rotated = rotate(frame, media.rotationDegrees)
            val aspect = if (rotated.height > 0) {
                rotated.width.toFloat() / rotated.height
            } else {
                16f / 9f
            }
            val width = THUMBNAIL_WIDTH
            val height = (width / aspect).roundToInt().coerceIn(48, 512)
            val scaled = Bitmap.createScaledBitmap(rotated, width, height, true)
            directory.mkdirs()
            val pending = ThumbnailNaming.temporaryFile(directory, output)
            temp = pending
            FileOutputStream(pending).use { stream ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, stream)
            }
            if (rotated !== frame) rotated.recycle()
            if (scaled !== rotated) scaled.recycle()
            frame.recycle()
            if (!pending.renameTo(output)) {
                return@withContext null
            }
            evictIfNeeded()
            output
        } catch (_: Exception) {
            null
        } finally {
            temp?.delete()
            retriever.release()
        }
    }

    fun load(file: File): Bitmap? = runCatching {
        BitmapFactory.decodeFile(file.absolutePath)
    }.getOrNull()

    private fun evictIfNeeded() {
        val files = directory.listFiles()?.filter {
            it.isFile && ThumbnailNaming.isCacheFile(it)
        } ?: return
        val entries = files.map {
            ProxyCacheEntry(it.absolutePath, it.length(), it.lastModified())
        }
        ProxyCache.evictionPlan(entries, MAX_CACHE_BYTES).forEach { entry ->
            runCatching { File(entry.path).delete() }
        }
    }

    private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees % 360 == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true,
        )
    }

    private companion object {
        const val THUMBNAIL_WIDTH = 256
        const val MAX_CACHE_BYTES = 64L * 1024L * 1024L
    }
}

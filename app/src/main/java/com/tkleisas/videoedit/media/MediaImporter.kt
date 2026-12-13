package com.tkleisas.videoedit.media

import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.tkleisas.videoedit.domain.Fps
import com.tkleisas.videoedit.domain.HdrKind
import com.tkleisas.videoedit.domain.MediaRef
import com.tkleisas.videoedit.domain.Micros
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Raw metadata extracted from a picked media URI. Pure and testable. */
data class ImportedMedia(
    val uri: String,
    val displayName: String,
    val durationUs: Long,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val frameRate: Double?,
    val hasAudio: Boolean,
    val isHdr: Boolean = false,
    val hdrKind: HdrKind = HdrKind.SDR,
)

object MediaRefMapper {

    fun toMediaRef(imported: ImportedMedia): MediaRef? {
        if (imported.durationUs <= 0L) return null
        val rotation = normalizeRotation(imported.rotationDegrees)
        val fps = imported.frameRate
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.let { Fps((it * 1_000.0).roundToInt().coerceAtLeast(1), 1_000) }

        return MediaRef(
            uri = imported.uri,
            displayName = imported.displayName.ifBlank { "Imported clip" },
            duration = Micros(imported.durationUs),
            width = imported.width.coerceAtLeast(0),
            height = imported.height.coerceAtLeast(0),
            rotationDegrees = rotation,
            fps = fps,
            hasAudio = imported.hasAudio,
            isHdr = imported.isHdr || imported.hdrKind != HdrKind.SDR,
            hdrKind = imported.hdrKind,
        )
    }

    fun normalizeRotation(degrees: Int): Int {
        val wrapped = ((degrees % 360) + 360) % 360
        return ((wrapped + 45) / 90 * 90) % 360
    }
}

/** Extracts metadata on a background thread; never throws at the call site. */
class AndroidMediaImporter(private val context: Context) {

    suspend fun read(uri: Uri): ImportedMedia? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (durationMs <= 0L) return@withContext null
            val hdrKind = detectHdrKind(uri)

            ImportedMedia(
                uri = uri.toString(),
                displayName = displayName(uri),
                durationUs = durationMs * 1_000L,
                width = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0,
                height = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0,
                rotationDegrees = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0,
                frameRate = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                    ?.toDoubleOrNull(),
                hasAudio = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes",
                isHdr = hdrKind != HdrKind.SDR,
                hdrKind = hdrKind,
            )
        } catch (_: RuntimeException) {
            null
        } finally {
            retriever.release()
        }
    }

    /**
     * PQ/HLG transfer or BT.2020 primaries mean the source needs tone mapping.
     * PQ and HLG are distinguished so the shader can use the right curve.
     */
    private fun detectHdrKind(uri: Uri): HdrKind {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var kind = HdrKind.SDR
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (!mime.startsWith("video/")) continue
                val transfer = if (format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                    format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                } else {
                    0
                }
                val standard = if (format.containsKey(MediaFormat.KEY_COLOR_STANDARD)) {
                    format.getInteger(MediaFormat.KEY_COLOR_STANDARD)
                } else {
                    0
                }
                kind = when {
                    transfer == MediaFormat.COLOR_TRANSFER_ST2084 -> HdrKind.PQ
                    transfer == MediaFormat.COLOR_TRANSFER_HLG -> HdrKind.HLG
                    standard == MediaFormat.COLOR_STANDARD_BT2020 -> HdrKind.BT2020
                    else -> HdrKind.SDR
                }
                break
            }
            kind
        } catch (_: Exception) {
            HdrKind.SDR
        } finally {
            extractor.release()
        }
    }

    private fun displayName(uri: Uri): String {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    cursor.getString(index)?.takeIf { it.isNotBlank() }?.let { return it }
                }
            }
        }
        return uri.lastPathSegment ?: "Imported clip"
    }
}

fun persistReadPermission(context: Context, uri: Uri) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
}

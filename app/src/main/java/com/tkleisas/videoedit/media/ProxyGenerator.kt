package com.tkleisas.videoedit.media

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Generates a 720p H.264 editing proxy. The proxy keeps audio so the preview
 * layer path can still use it, while export always reads the original URI.
 *
 * Media3 Transformer requires its lifecycle calls (including cancel) on the
 * application main thread; only cheap file checks are done here before start.
 */
@OptIn(UnstableApi::class)
class ProxyGenerator(private val context: Context) {

    suspend fun generate(sourceUri: Uri, outputDir: File): Result<File> {
        val output = File(outputDir, "${hash(sourceUri.toString())}-720.mp4")
        if (output.isFile && output.length() > 0L) {
            return Result.success(output)
        }

        return withContext(Dispatchers.Main.immediate) {
            try {
                outputDir.mkdirs()
                output.delete()

                val mediaItem = MediaItem.fromUri(sourceUri)
                val edited = EditedMediaItem.Builder(mediaItem)
                    .setEffects(
                        Effects(
                            emptyList(),
                            listOf(Presentation.createForHeight(720)),
                        ),
                    )
                    .build()

                suspendCancellableCoroutine<Unit> { continuation ->
                    val transformer = Transformer.Builder(context)
                        .setVideoMimeType(MimeTypes.VIDEO_H264)
                        .setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(
                                composition: Composition,
                                exportResult: ExportResult,
                            ) {
                                if (continuation.isActive) continuation.resume(Unit)
                            }

                            override fun onError(
                                composition: Composition,
                                exportResult: ExportResult,
                                exportException: ExportException,
                            ) {
                                if (continuation.isActive) {
                                    continuation.resumeWithException(exportException)
                                }
                            }
                        })
                        .build()
                    continuation.invokeOnCancellation {
                        Handler(Looper.getMainLooper()).post {
                            runCatching { transformer.cancel() }
                            output.delete()
                        }
                    }
                    try {
                        transformer.start(edited, output.absolutePath)
                    } catch (error: Exception) {
                        runCatching { transformer.cancel() }
                        output.delete()
                        if (continuation.isActive) {
                            continuation.resumeWithException(error)
                        }
                    }
                }
                if (output.isFile && output.length() > 0L) {
                    Result.success(output)
                } else {
                    Result.failure(IllegalStateException("Proxy generation produced no file"))
                }
            } catch (error: Exception) {
                output.delete()
                Result.failure(error)
            }
        }
    }

    private fun hash(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }.take(32)
    }
}

package com.tkleisas.videoedit.media

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.media.ImageReader
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.tkleisas.videoedit.domain.Clip
import com.tkleisas.videoedit.domain.ExportPlan
import com.tkleisas.videoedit.domain.Project
import com.tkleisas.videoedit.domain.SubtitlePlan
import com.tkleisas.videoedit.domain.TrackKind
import com.tkleisas.videoedit.domain.duration
import com.tkleisas.videoedit.engine.ExportEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * GIF export through the same native render graph. Frames are rendered into an
 * ImageReader surface (RGBA) instead of an encoder, paced only by decoder
 * readiness, then quantized and LZW-compressed by [GifEncoder].
 *
 * GIF is deliberately short and small: 480 px short side and a 15 s cap.
 */
class GifExporter(private val context: Context) {

    private data class PreparedClip(
        val clip: Clip,
        val fd: Int,
        val fdOffset: Long,
        val fdLength: Long,
        val surfaceTexture: SurfaceTexture,
        val overlay: Boolean,
        var ownershipTransferred: Boolean = false,
    )

    suspend fun export(
        project: Project,
        destination: Uri,
        options: ExportOptions?,
        onProgress: (Int) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            exportBlocking(project, destination, options, onProgress)
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "gif export failed", error)
            Result.failure(error)
        }
    }

    private suspend fun exportBlocking(
        project: Project,
        destination: Uri,
        options: ExportOptions?,
        onProgress: (Int) -> Unit,
    ) {
        val durationUs = project.duration().value
        require(durationUs > 0L) { "Timeline is empty" }
        require(durationUs <= MAX_DURATION_US) {
            "GIF export is limited to ${MAX_DURATION_US / 1_000_000} seconds"
        }
        require(project.tracks.none { track -> track.clips.any { it.media.isHdr } }) {
            "HDR clips need tone mapping before export; convert them to SDR first"
        }

        val videoTracks = project.tracks.filter {
            it.kind == TrackKind.VIDEO && !it.hidden && it.clips.isNotEmpty()
        }
        val videoTrack = videoTracks.firstOrNull() ?: error("No video clips to export")
        val overlayTrack = videoTracks.getOrNull(1)

        val width = (options?.width ?: 854) and 1.inv()
        val height = (options?.height ?: 480) and 1.inv()
        require(width > 0 && height > 0) { "Invalid GIF size" }

        val exportClips = buildList {
            videoTrack.clips.forEach { add(it to false) }
            overlayTrack?.clips?.forEach { add(it to true) }
        }
            .filter { (clip, _) ->
                clip.media.uri.startsWith("content://") ||
                    clip.media.uri.startsWith("file://")
            }
            .sortedBy { (clip, _) -> clip.start.value }
        require(exportClips.isNotEmpty()) { "No decodable clips to export" }

        val projectFps = project.fps.num.toDouble() / project.fps.den
        val step = max(1, (projectFps / GIF_FPS).roundToInt())
        val frameCount = ExportPlan.frameCount(durationUs, project.fps)
        val gifFrames = ((frameCount + step - 1) / step).coerceAtLeast(1L)
        val delayCs = max(1, (100.0 * step / projectFps).roundToInt())

        val prepared = mutableListOf<PreparedClip>()
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        val encoder = GifEncoder(width, height)
        val temp = File(context.cacheDir, "gif-${UUID.randomUUID()}.gif")
        var renderer: ExportEngine? = null

        try {
            val opener = MediaFdOpener(context)
            for ((clip, isOverlay) in exportClips) {
                val opened = opener.open(Uri.parse(clip.media.uri))
                    ?: error("Could not open ${clip.media.displayName}")
                prepared += PreparedClip(
                    clip = clip,
                    fd = opened.fd,
                    fdOffset = opened.offset,
                    fdLength = opened.length,
                    surfaceTexture = SurfaceTexture(false),
                    overlay = isOverlay,
                )
            }

            val engine = ExportEngine()
            renderer = engine
            check(
                engine.open(
                    surface = reader.surface,
                    width = width,
                    height = height,
                    projectAspect = project.canvas.aspectRatio,
                    durationUs = durationUs,
                ),
            ) { "Could not start GIF renderer" }
            engine.setPacingEnabled(false)

            for (preparedClip in prepared) {
                val added = engine.addClip(
                    fd = preparedClip.fd,
                    fdOffset = preparedClip.fdOffset,
                    fdLength = preparedClip.fdLength,
                    timelineStartUs = preparedClip.clip.start.value,
                    sourceInUs = preparedClip.clip.sourceIn.value,
                    sourceOutUs = preparedClip.clip.sourceOut.value,
                    speed = preparedClip.clip.speed,
                    surfaceTexture = preparedClip.surfaceTexture,
                    aspect = preparedClip.clip.media.displayAspectRatio,
                    scale = preparedClip.clip.transform.scale,
                    rotationDegrees = preparedClip.clip.transform.rotationDegrees,
                    translateX = preparedClip.clip.transform.translateX,
                    translateY = preparedClip.clip.transform.translateY,
                    overlay = preparedClip.overlay,
                )
                preparedClip.ownershipTransferred = true
                check(added) { "Could not add ${preparedClip.clip.media.displayName}" }
            }

            addTransitions(engine, project, prepared)

            val subtitleCues = project.tracks
                .firstOrNull { it.kind == TrackKind.SUBTITLE && !it.hidden }
                ?.cues
                ?.sortedBy { it.start.value }
                .orEmpty()
            var activeSubtitleId: String? = null
            var written = 0L

            val stepLong = step.toLong()
            for (frame in 0L until frameCount step stepLong) {
                coroutineContext.ensureActive()
                val timeUs = ExportPlan.timeUsForFrame(frame, project.fps)
                val activeSubtitle = SubtitlePlan.activeAt(subtitleCues, timeUs)
                if (activeSubtitle?.id != activeSubtitleId) {
                    activeSubtitleId = activeSubtitle?.id
                    if (activeSubtitle == null) {
                        engine.clearSubtitle()
                    } else {
                        val bitmap = SubtitleBurnIn.render(activeSubtitle, width, height)
                        engine.setSubtitle(bitmap)
                        bitmap.recycle()
                    }
                }
                check(
                    engine.renderFrame(
                        timeUs = timeUs,
                        presentationTimeNs = timeUs * 1_000L,
                    ),
                ) { "GIF renderer failed at frame $frame" }

                val image = acquireImage(reader)
                if (image == null) {
                    Log.w(TAG, "no ImageReader buffer for frame $frame")
                } else {
                    try {
                        encoder.addFrame(readArgb(image, width, height), delayCs)
                    } finally {
                        image.close()
                    }
                }
                written++
                if (frame == 0L || written % 5L == 0L || frame + step >= frameCount) {
                    onProgress((written * 100 / gifFrames).toInt().coerceIn(0, 100))
                }
            }

            temp.writeBytes(encoder.finish())
            context.contentResolver.openOutputStream(destination)?.use { output ->
                temp.inputStream().use { input -> input.copyTo(output) }
            } ?: error("Could not open GIF destination")
            onProgress(100)
        } finally {
            runCatching { renderer?.close() }
            reader.close()
            prepared.forEach { preparedClip ->
                if (!preparedClip.ownershipTransferred) {
                    runCatching {
                        ParcelFileDescriptor.adoptFd(preparedClip.fd).close()
                    }
                }
                runCatching { preparedClip.surfaceTexture.release() }
            }
            temp.delete()
        }
    }

    private fun addTransitions(
        engine: ExportEngine,
        project: Project,
        prepared: List<PreparedClip>,
    ) {
        val indexById = prepared
            .mapIndexedNotNull { index, preparedClip ->
                if (preparedClip.overlay) null else preparedClip.clip.id to index
            }
            .toMap()
        for (transition in project.transitions) {
            val fromIndex = indexById[transition.fromClipId] ?: continue
            val toIndex = indexById[transition.toClipId] ?: continue
            val fromClip = prepared[fromIndex].clip
            val toClip = prepared[toIndex].clip
            if (fromClip.end != toClip.start) continue
            val half = transition.duration.value / 2L
            val cut = toClip.start.value
            engine.addTransition(
                fromIndex = fromIndex,
                toIndex = toIndex,
                startUs = cut - half,
                endUs = cut + half,
                kind = transition.kind.ordinal,
            )
        }
    }

    private fun acquireImage(reader: ImageReader): android.media.Image? {
        repeat(50) {
            val image = runCatching { reader.acquireLatestImage() }.getOrNull()
            if (image != null) return image
            Thread.sleep(2)
        }
        return null
    }

    private fun readArgb(
        image: android.media.Image,
        width: Int,
        height: Int,
    ): IntArray {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val row = ByteArray(rowStride)
        val argb = IntArray(width * height)
        for (y in 0 until height) {
            buffer.position(y * rowStride)
            val count = minOf(rowStride, buffer.remaining())
            buffer.get(row, 0, count)
            var source = 0
            val destination = y * width
            for (x in 0 until width) {
                val r = row[source].toInt() and 0xFF
                val g = row[source + 1].toInt() and 0xFF
                val b = row[source + 2].toInt() and 0xFF
                argb[destination + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                source += pixelStride
            }
        }
        return argb
    }

    private companion object {
        const val TAG = "VideoEditGif"
        const val GIF_FPS = 10.0
        const val MAX_DURATION_US = 15_000_000L
    }
}

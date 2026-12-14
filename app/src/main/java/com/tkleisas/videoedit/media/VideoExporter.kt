package com.tkleisas.videoedit.media

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.Surface
import android.util.Log
import com.tkleisas.videoedit.audio.AacEncoder
import com.tkleisas.videoedit.audio.AudioMixdown
import com.tkleisas.videoedit.audio.EncodedAudio
import com.tkleisas.videoedit.audio.OpusEncoder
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
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * MP4 export: native GL renders video into a MediaCodec encoder surface and
 * Kotlin mixes/encodes AAC audio. The frame schedule is [ExportPlan];
 * MediaMuxer owns the container. Audio mixdown is limited to 10 minutes in
 * this build.
 *
 * The whole render loop runs on one IO thread with no suspension points after
 * the EGL context is created.
 */
class VideoExporter(private val context: Context) {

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
        options: ExportOptions? = null,
        onProgress: (Int) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            exportBlocking(project, destination, options, onProgress)
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "export failed", error)
            Result.failure(error)
        }
    }

    private suspend fun exportBlocking(
        project: Project,
        destination: Uri,
        options: ExportOptions?,
        onProgress: (Int) -> Unit,
    ) {
        val videoTracks = project.tracks.filter {
            it.kind == TrackKind.VIDEO && !it.hidden && it.clips.isNotEmpty()
        }
        val videoTrack = videoTracks.firstOrNull()
            ?: error("No video clips to export")
        val overlayTrack = videoTracks.getOrNull(1)

        val exportFormat = options?.format ?: ExportFormat.MP4
        if (exportFormat == ExportFormat.WEBM && !ExportCapabilities.supportsVp8) {
            error("WebM needs a VP8 encoder, which this device does not expose")
        }
        val width = (options?.width ?: project.canvas.width) and 1.inv()
        val height = (options?.height ?: project.canvas.height) and 1.inv()
        val videoMime = options?.videoMime ?: MediaFormat.MIMETYPE_VIDEO_AVC
        require(width > 0 && height > 0) { "Invalid canvas size" }

        val outputFps = options?.fps ?: project.fps
        val fpsInt = (outputFps.num.toDouble() / outputFps.den).roundToInt().coerceAtLeast(1)
        val durationUs = project.duration().value
        val frameCount = ExportPlan.frameCount(durationUs, outputFps)
        require(frameCount > 0) { "Timeline is empty" }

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

        val prepared = mutableListOf<PreparedClip>()
        val temp = File(
            context.cacheDir,
            "export-${UUID.randomUUID()}.${exportFormat.extension}",
        )
        val audioWav = File(context.cacheDir, "mix-${UUID.randomUUID()}.wav")
        var codec: MediaCodec? = null
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var renderer: ExportEngine? = null
        var encodedAudio: EncodedAudio? = null

        try {
            val audioSources = project.tracks.any { track ->
                when (track.kind) {
                    TrackKind.AUDIO -> !track.muted && track.clips.any {
                        it.media.uri.startsWith("content://") || it.media.uri.startsWith("file://")
                    }

                    TrackKind.VIDEO -> !track.hidden && !track.muted && track.clips.any {
                        it.media.hasAudio &&
                            (it.media.uri.startsWith("content://") ||
                                it.media.uri.startsWith("file://"))
                    }

                    TrackKind.SUBTITLE -> false
                }
            }
            if (audioSources && exportFormat.hasAudio) {
                if (exportFormat == ExportFormat.WEBM && !ExportCapabilities.supportsOpus) {
                    error("This project has audio; WebM needs an Opus encoder")
                }
                AudioMixdown(context).render(project, audioWav).getOrThrow()
                encodedAudio = if (exportFormat == ExportFormat.WEBM) {
                    OpusEncoder().encode(audioWav)
                } else {
                    AacEncoder().encode(audioWav)
                }
                checkNotNull(encodedAudio) { "Audio encoding produced no samples" }
            }

            val opener = MediaFdOpener(context)
            for ((clip, isOverlay) in exportClips) {
                val opened = opener.open(Uri.parse(clip.media.uri))
                    ?: error("Could not open ${clip.media.displayName}")
                val surfaceTexture = SurfaceTexture(false)
                prepared += PreparedClip(
                    clip = clip,
                    fd = opened.fd,
                    fdOffset = opened.offset,
                    fdLength = opened.length,
                    surfaceTexture = surfaceTexture,
                    overlay = isOverlay,
                )
            }

            val format = MediaFormat.createVideoFormat(
                videoMime,
                width,
                height,
            ).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateFor(width, height))
                setInteger(MediaFormat.KEY_FRAME_RATE, fpsInt)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val encoder = MediaCodec.createEncoderByType(videoMime)
            codec = encoder
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val encoderInputSurface = encoder.createInputSurface()
            inputSurface = encoderInputSurface
            encoder.start()

            val muxerFormat = if (exportFormat == ExportFormat.WEBM) {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
            } else {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            }
            val activeMuxer = MediaMuxer(temp.absolutePath, muxerFormat)
            muxer = activeMuxer
            val engine = ExportEngine()
            renderer = engine
            check(
                engine.open(
                    surface = encoderInputSurface,
                    width = width,
                    height = height,
                    projectAspect = project.canvas.aspectRatio,
                    durationUs = durationUs,
                ),
            ) { "Could not start export renderer" }
            // Let the frame loop run ahead only as far as the encoder accepts
            // output; waiting for an encoder output frame is the backpressure
            // signal for the surface-input path.
            engine.setPacingEnabled(false)

            for (preparedClip in prepared) {
                val added = engine.addClip(
                    fd = preparedClip.fd,
                    fdOffset = preparedClip.fdOffset,
                    fdLength = preparedClip.fdLength,
                    timelineStartUs = preparedClip.clip.start.value,
                    sourceInUs = preparedClip.clip.sourceIn.value,
                    sourceOutUs = preparedClip.clip.sourceOut.value,
                    sourceDurationUs = preparedClip.clip.media.duration.value,
                    speed = preparedClip.clip.speed,
                    surfaceTexture = preparedClip.surfaceTexture,
                    aspect = preparedClip.clip.media.displayAspectRatio,
                    scale = preparedClip.clip.transform.scale,
                    rotationDegrees = preparedClip.clip.transform.rotationDegrees,
                    translateX = preparedClip.clip.transform.translateX,
                    translateY = preparedClip.clip.transform.translateY,
                    overlay = preparedClip.overlay,
                    hdrKind = preparedClip.clip.media.effectiveHdrKind.ordinal,
                )
                // The native side owns the fd whether addClip succeeded or failed.
                preparedClip.ownershipTransferred = true
                check(added) { "Could not add ${preparedClip.clip.media.displayName}" }
            }

            val clipIndexById = prepared
                .mapIndexedNotNull { index, preparedClip ->
                    if (preparedClip.overlay) null else preparedClip.clip.id to index
                }
                .toMap()
            for (transition in project.transitions) {
                val fromIndex = clipIndexById[transition.fromClipId] ?: continue
                val toIndex = clipIndexById[transition.toClipId] ?: continue
                val toClip = prepared.firstOrNull { it.clip.id == transition.toClipId }?.clip
                    ?: continue
                val fromClip = prepared.firstOrNull { it.clip.id == transition.fromClipId }?.clip
                    ?: continue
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

            val bufferInfo = MediaCodec.BufferInfo()
            var trackIndex = -1

            fun nowUs(): Long = System.nanoTime() / 1_000L

            suspend fun drain(endOfStream: Boolean) {
                val deadline = nowUs() + if (endOfStream) {
                    EOS_DRAIN_TIMEOUT_US
                } else {
                    FRAME_DRAIN_TIMEOUT_US
                }
                val policy = EncoderDrainPolicy(endOfStream, deadline)
                while (true) {
                    coroutineContext.ensureActive()
                    val remaining = (deadline - nowUs()).coerceAtLeast(0L)
                    val timeoutUs = minOf(remaining, DEQUEUE_SLICE_US)
                    val outIndex = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
                    val event = when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> DrainEvent.TryAgain
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) {
                                error("Encoder format changed twice")
                            }
                            trackIndex = activeMuxer.addTrack(encoder.outputFormat)
                            val audioTrack = encodedAudio?.let {
                                activeMuxer.addTrack(it.format)
                            } ?: -1
                            activeMuxer.start()
                            muxerStarted = true
                            if (encodedAudio != null && audioTrack >= 0) {
                                val sampleInfo = MediaCodec.BufferInfo()
                                for (sample in encodedAudio.samples) {
                                    sampleInfo.set(
                                        0,
                                        sample.bytes.size,
                                        sample.presentationTimeUs,
                                        sample.flags,
                                    )
                                    activeMuxer.writeSampleData(
                                        audioTrack,
                                        ByteBuffer.wrap(sample.bytes),
                                        sampleInfo,
                                    )
                                }
                            }
                            DrainEvent.FormatChanged
                        }

                        outIndex >= 0 -> {
                            val output = encoder.getOutputBuffer(outIndex)
                            if (
                                output != null &&
                                bufferInfo.size > 0 &&
                                muxerStarted &&
                                trackIndex >= 0
                            ) {
                                output.position(bufferInfo.offset)
                                output.limit(bufferInfo.offset + bufferInfo.size)
                                activeMuxer.writeSampleData(trackIndex, output, bufferInfo)
                            }
                            val event = DrainEvent.Output(
                                size = bufferInfo.size,
                                isCodecConfig = (
                                    bufferInfo.flags and
                                        MediaCodec.BUFFER_FLAG_CODEC_CONFIG
                                    ) != 0,
                                isEndOfStream = (
                                    bufferInfo.flags and
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    ) != 0,
                            )
                            encoder.releaseOutputBuffer(outIndex, false)
                            event
                        }

                        else -> DrainEvent.TryAgain
                    }
                    when (val action = policy.onEvent(event, nowUs())) {
                        DrainAction.Continue -> Unit
                        DrainAction.ReturnToFrameLoop -> return
                        DrainAction.Finished -> return
                        is DrainAction.Fail -> error(action.reason)
                    }
                }
            }

            val subtitleCues = project.tracks
                .firstOrNull { it.kind == TrackKind.SUBTITLE && !it.hidden }
                ?.cues
                ?.sortedBy { it.start.value }
                .orEmpty()
            var activeSubtitleId: String? = null

            for (frame in 0 until frameCount) {
                coroutineContext.ensureActive()
                val timeUs = ExportPlan.timeUsForFrame(frame, outputFps)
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
                        presentationTimeNs = ExportPlan.presentationTimeNs(frame, outputFps),
                    ),
                ) { "Renderer failed at frame $frame" }
                drain(endOfStream = false)
                if (frame % 10L == 0L || frame == frameCount - 1) {
                    onProgress(((frame + 1) * 100 / frameCount).toInt().coerceIn(0, 100))
                }
            }

            encoder.signalEndOfInputStream()
            drain(endOfStream = true)
            check(muxerStarted) { "Encoder produced no output format" }

            activeMuxer.stop()
            muxerStarted = false
            activeMuxer.release()
            muxer = null

            validateVideoTrack(temp, frameCount)

            context.contentResolver.openOutputStream(destination)?.use { output ->
                temp.inputStream().use { input -> input.copyTo(output) }
            } ?: error("Could not open export destination")

            onProgress(100)
        } finally {
            runCatching { renderer?.close() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { inputSurface?.release() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            prepared.forEach { preparedClip ->
                if (!preparedClip.ownershipTransferred) {
                    runCatching {
                        ParcelFileDescriptor.adoptFd(preparedClip.fd).close()
                    }
                }
                runCatching { preparedClip.surfaceTexture.release() }
            }
            temp.delete()
            audioWav.delete()
        }
    }

    /** Re-read the muxed file so dropped frames fail loudly before publishing. */
    private fun validateVideoTrack(file: File, expectedFrames: Long) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var track = -1
            for (index in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(index)
                    .getString(MediaFormat.KEY_MIME)
                    .orEmpty()
                if (mime.startsWith("video/")) {
                    track = index
                    break
                }
            }
            check(track >= 0) { "Exported file has no video track" }
            extractor.selectTrack(track)
            var count = 0L
            var lastSampleUs = -1L
            while (true) {
                val sampleUs = extractor.sampleTime
                if (sampleUs < 0L) break
                check(sampleUs > lastSampleUs) {
                    "Exported timestamps are not monotonic at frame $count"
                }
                lastSampleUs = sampleUs
                count++
                if (!extractor.advance()) break
            }
            check(count == expectedFrames) {
                "Encoder dropped frames: $count/$expectedFrames"
            }
            Log.i(TAG, "validated $count frames")
        } finally {
            extractor.release()
        }
    }

    private companion object {
        const val TAG = "VideoEditExporter"
        const val FRAME_DRAIN_TIMEOUT_US = 5_000_000L
        const val EOS_DRAIN_TIMEOUT_US = 30_000_000L
        const val DEQUEUE_SLICE_US = 100_000L
    }

    private fun bitrateFor(width: Int, height: Int): Int =
        (width.toLong() * height.toLong() * 4L)
            .coerceIn(2_000_000L, 24_000_000L)
            .toInt()
}

package com.tkleisas.videoedit.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import com.tkleisas.videoedit.domain.Project
import com.tkleisas.videoedit.domain.TrackKind
import com.tkleisas.videoedit.domain.Transition
import com.tkleisas.videoedit.domain.TransitionAudio
import com.tkleisas.videoedit.domain.duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

private const val SAMPLE_RATE = 48_000
private const val CHANNELS = 2
private const val BYTES_PER_SAMPLE = 2
private const val TAG = "VideoEditMixdown"
private const val CANCELLATION_CHECK_INTERVAL = 4_096

/**
 * Renders the audible timeline to a 48 kHz stereo 16-bit WAV:
 * - audio-track clips,
 * - embedded audio from video clips with `hasAudio`,
 * mixed with volume and fades.
 *
 * Clip speed != 1 is currently played at source rate; that is a documented
 * limitation until the shared audio stretch path lands.
 */
class AudioMixdown(private val context: Context) {

    private data class Fade(
        val transition: Transition,
        val cutUs: Long,
    )

    private data class Spec(
        val clipId: String,
        val uri: String,
        val sourceInUs: Long,
        val sourceOutUs: Long,
        val timelineStartUs: Long,
        val volume: Float,
        val fadeInUs: Long,
        val fadeOutUs: Long,
        val durationUs: Long,
        val fades: List<Fade> = emptyList(),
    )

    suspend fun render(project: Project, outputWav: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val durationUs = project.duration().value
                require(durationUs > 0L) { "Timeline is empty" }
                val masterFrames = ceil(durationUs / 1_000_000.0 * SAMPLE_RATE)
                    .toLong()
                    .coerceAtLeast(1L)
                require(masterFrames <= 48_000L * 60L * 10L) {
                    "Audio mixdown is limited to 10 minutes in this build"
                }
                val master = ShortArray((masterFrames * CHANNELS).toInt())

                val specs = buildSpecs(project)
                for (spec in specs) {
                    if (!spec.uri.startsWith("content://") && !spec.uri.startsWith("file://")) {
                        continue
                    }
                    val pcm = decodeClip(spec) ?: continue
                    mixIntoMaster(master, spec, pcm)
                }
                writeWav(outputWav, master)
                outputWav
            }
        }

    private fun buildSpecs(project: Project): List<Spec> {
        val specs = mutableListOf<Spec>()
        for (track in project.tracks) {
            if (track.hidden) continue
            when (track.kind) {
                TrackKind.AUDIO -> {
                    if (track.muted) continue
                    track.clips.forEach { clip ->
                        specs += Spec(
                            clipId = clip.id,
                            uri = clip.media.uri,
                            sourceInUs = clip.sourceIn.value,
                            sourceOutUs = clip.sourceOut.value,
                            timelineStartUs = clip.start.value,
                            volume = clip.volume,
                            fadeInUs = clip.fadeIn.value,
                            fadeOutUs = clip.fadeOut.value,
                            durationUs = clip.duration.value,
                        )
                    }
                }

                TrackKind.VIDEO -> {
                    if (track.muted) continue
                    val clipStarts = track.clips.associate { it.id to it.start.value }
                    track.clips.forEach { clip ->
                        if (!clip.media.hasAudio) return@forEach
                        val fades = project.transitions.mapNotNull { transition ->
                            val cutUs = clipStarts[transition.toClipId]
                                ?: return@mapNotNull null
                            if (transition.fromClipId == clip.id ||
                                transition.toClipId == clip.id
                            ) {
                                Fade(transition, cutUs)
                            } else {
                                null
                            }
                        }
                        specs += Spec(
                            clipId = clip.id,
                            uri = clip.media.uri,
                            sourceInUs = clip.sourceIn.value,
                            sourceOutUs = clip.sourceOut.value,
                            timelineStartUs = clip.start.value,
                            volume = clip.volume,
                            fadeInUs = clip.fadeIn.value,
                            fadeOutUs = clip.fadeOut.value,
                            durationUs = clip.duration.value,
                            fades = fades,
                        )
                    }
                }

                TrackKind.SUBTITLE -> Unit
            }
        }
        return specs
    }

    /**
     * Decodes the requested source range and linearly resamples it to 48 kHz
     * stereo. Returns interleaved shorts.
     */
    private suspend fun decodeClip(spec: Spec): ShortArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, Uri.parse(spec.uri), null)
            var audioTrack = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    inputFormat = format
                    break
                }
            }
            if (audioTrack < 0 || inputFormat == null) return null

            extractor.selectTrack(audioTrack)
            val sourceRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val sourceChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            if (spec.sourceInUs > 0L) {
                extractor.seekTo(spec.sourceInUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val sourceSamples = FloatList()
            var rate = sourceRate
            var channels = sourceChannels
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            var inputEos = false
            var outputEos = false
            var stop = false
            val info = MediaCodec.BufferInfo()
            val deadline = System.currentTimeMillis() + 60_000L

            while (!outputEos && !stop && System.currentTimeMillis() < deadline) {
                currentCoroutineContext().ensureActive()
                if (!inputEos) {
                    val inIndex = codec.dequeueInputBuffer(5_000L)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(
                                inIndex,
                                0,
                                0,
                                0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputEos = true
                        } else {
                            codec.queueInputBuffer(
                                inIndex,
                                0,
                                size,
                                extractor.sampleTime,
                                0,
                            )
                            extractor.advance()
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(info, 5_000L)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val output = codec.outputFormat
                        rate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (output.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            encoding = output.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }

                    outIndex >= 0 -> {
                        val buffer = codec.getOutputBuffer(outIndex)
                        if (buffer != null && info.size > 0) {
                            buffer.order(ByteOrder.nativeOrder())
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val bytesPerSample =
                                if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else BYTES_PER_SAMPLE
                            val bytesPerFrame = bytesPerSample * channels
                            val frames = info.size / bytesPerFrame
                            for (frame in 0 until frames) {
                                if (frame % CANCELLATION_CHECK_INTERVAL == 0) {
                                    currentCoroutineContext().ensureActive()
                                }
                                val sourceUs = info.presentationTimeUs +
                                    (frame.toDouble() / rate * 1_000_000.0).toLong()
                                // Consume the whole frame before the preroll
                                // check; otherwise skipped frames leave the
                                // buffer pointer in the wrong place.
                                val frame = PcmFrame.read(
                                    buffer = buffer,
                                    channels = channels,
                                    floatEncoding =
                                        encoding == AudioFormat.ENCODING_PCM_FLOAT,
                                )
                                if (!PcmFrame.inRange(
                                        sourceUs,
                                        spec.sourceInUs,
                                        spec.sourceOutUs,
                                    )
                                ) {
                                    if (sourceUs >= spec.sourceOutUs) stop = true
                                    if (stop) break
                                    continue
                                }
                                sourceSamples.add(frame.left, frame.right)
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputEos = true
                        }
                    }
                }
            }

            val decodedFrames = sourceSamples.size
            if (decodedFrames == 0) return null
            val targetFrames = (decodedFrames.toDouble() * SAMPLE_RATE / rate).roundToInt()
            val output = ShortArray(targetFrames * CHANNELS)
            for (i in 0 until targetFrames) {
                if (i % CANCELLATION_CHECK_INTERVAL == 0) {
                    currentCoroutineContext().ensureActive()
                }
                val sourcePos = i.toDouble() * rate / SAMPLE_RATE
                val lo = sourcePos.toInt().coerceIn(0, decodedFrames - 1)
                val hi = (lo + 1).coerceAtMost(decodedFrames - 1)
                val t = (sourcePos - lo).toFloat()
                val l = sourceSamples.left(lo) * (1f - t) + sourceSamples.left(hi) * t
                val r = sourceSamples.right(lo) * (1f - t) + sourceSamples.right(hi) * t
                val index = i * CHANNELS
                output[index] = (l.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
                output[index + 1] = (r.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
            }
            return output
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "decode failed ${spec.uri}: ${error.message}")
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private suspend fun mixIntoMaster(master: ShortArray, spec: Spec, pcm: ShortArray) {
        val startFrame = (spec.timelineStartUs / 1_000_000.0 * SAMPLE_RATE).roundToInt()
        val frames = pcm.size / CHANNELS
        for (frame in 0 until frames) {
            if (frame % CANCELLATION_CHECK_INTERVAL == 0) {
                currentCoroutineContext().ensureActive()
            }
            val masterFrame = startFrame + frame
            val base = masterFrame * CHANNELS
            if (base < 0 || base + 1 >= master.size) continue
            val timelineUs = spec.timelineStartUs +
                (frame.toDouble() / SAMPLE_RATE * 1_000_000.0).toLong()
            val endUs = spec.timelineStartUs + spec.durationUs
            var transitionGain = 1f
            for (fade in spec.fades) {
                transitionGain *= TransitionAudio.gainAt(
                    transition = fade.transition,
                    cutUs = fade.cutUs,
                    clipId = spec.clipId,
                    timelineUs = timelineUs,
                )
            }
            val gain = AudioGain.at(
                volume = spec.volume,
                timelineUs = timelineUs,
                startUs = spec.timelineStartUs,
                endUs = endUs,
                fadeInUs = spec.fadeInUs,
                fadeOutUs = spec.fadeOutUs,
            ) * transitionGain
            addSample(master, base, (pcm[frame * CHANNELS] * gain).toInt())
            addSample(master, base + 1, (pcm[frame * CHANNELS + 1] * gain).toInt())
        }
    }

    private fun addSample(master: ShortArray, index: Int, value: Int) {
        val mixed = master[index].toInt() + value
        master[index] = max(Short.MIN_VALUE.toInt(), minOf(Short.MAX_VALUE.toInt(), mixed)).toShort()
    }

    private suspend fun writeWav(file: File, samples: ShortArray) {
        BufferedOutputStream(FileOutputStream(file)).use { output ->
            val dataBytes = samples.size * BYTES_PER_SAMPLE
            output.write("RIFF".toByteArray())
            writeIntLe(output, 36 + dataBytes)
            output.write("WAVE".toByteArray())
            output.write("fmt ".toByteArray())
            writeIntLe(output, 16)
            writeShortLe(output, 1)
            writeShortLe(output, CHANNELS)
            writeIntLe(output, SAMPLE_RATE)
            writeIntLe(output, SAMPLE_RATE * CHANNELS * BYTES_PER_SAMPLE)
            writeShortLe(output, CHANNELS * BYTES_PER_SAMPLE)
            writeShortLe(output, 16)
            output.write("data".toByteArray())
            writeIntLe(output, dataBytes)
            for (index in samples.indices) {
                if (index % CANCELLATION_CHECK_INTERVAL == 0) {
                    currentCoroutineContext().ensureActive()
                }
                val sample = samples[index]
                output.write(sample.toInt() and 0xFF)
                output.write((sample.toInt() shr 8) and 0xFF)
            }
        }
    }

    private fun writeIntLe(output: java.io.OutputStream, value: Int) {
        output.write(value and 0xFF)
        output.write((value shr 8) and 0xFF)
        output.write((value shr 16) and 0xFF)
        output.write((value shr 24) and 0xFF)
    }

    private fun writeShortLe(output: java.io.OutputStream, value: Int) {
        output.write(value and 0xFF)
        output.write((value shr 8) and 0xFF)
    }

    /** Growable interleaved stereo float buffer. */
    private class FloatList {
        private var data = FloatArray(2048)
        var size: Int = 0
            private set

        fun add(left: Float, right: Float) {
            if ((size + 1) * 2 >= data.size) {
                data = data.copyOf(data.size * 2)
            }
            data[size * 2] = left
            data[size * 2 + 1] = right
            size++
        }

        fun left(index: Int): Float = data[index * 2]
        fun right(index: Int): Float = data[index * 2 + 1]
    }
}

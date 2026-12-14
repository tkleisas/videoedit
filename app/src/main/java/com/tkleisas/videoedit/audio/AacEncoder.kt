package com.tkleisas.videoedit.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer

data class EncodedAudioSample(
    val bytes: ByteArray,
    val presentationTimeUs: Long,
    val flags: Int,
)

data class EncodedAudio(
    val format: MediaFormat,
    val samples: List<EncodedAudioSample>,
)

/**
 * Encodes the mixed 48 kHz stereo WAV into AAC-LC. Samples are buffered so the
 * video muxer can add both tracks before it starts.
 */
class AacEncoder {

    suspend fun encode(wavFile: File): EncodedAudio? {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                48_000,
                2,
            ).apply {
                setInteger(
                    MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectLC,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32_768)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val samples = mutableListOf<EncodedAudioSample>()
            var outputFormat: MediaFormat? = null
            val info = MediaCodec.BufferInfo()
            var pcmBytesFed = 0L
            var inputEos = false
            var outputEos = false

            FileInputStream(wavFile).use { input ->
                var headerRemaining = 44
                while (headerRemaining > 0) {
                    val skipped = input.skip(headerRemaining.toLong())
                    if (skipped <= 0L) break
                    headerRemaining -= skipped.toInt()
                }
                val chunk = ByteArray(16_384)
                val deadlineNs = System.nanoTime() + ENCODE_TIMEOUT_NS
                while (!outputEos) {
                    currentCoroutineContext().ensureActive()
                    check(System.nanoTime() < deadlineNs) { "AAC encoding timed out" }
                    if (!inputEos) {
                        val inIndex = codec.dequeueInputBuffer(10_000L)
                        if (inIndex >= 0) {
                            val inputBuffer = codec.getInputBuffer(inIndex)!!
                            inputBuffer.clear()
                            val read = input.read(chunk)
                            if (read < 0) {
                                codec.queueInputBuffer(
                                    inIndex,
                                    0,
                                    0,
                                    pcmBytesFed / 4L * 1_000_000L / 48_000L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputEos = true
                            } else {
                                inputBuffer.put(chunk, 0, read)
                                codec.queueInputBuffer(
                                    inIndex,
                                    0,
                                    read,
                                    pcmBytesFed / 4L * 1_000_000L / 48_000L,
                                    0,
                                )
                                pcmBytesFed += read
                            }
                        }
                    }

                    val outIndex = codec.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            outputFormat = codec.outputFormat
                        }

                        outIndex >= 0 -> {
                            val output = codec.getOutputBuffer(outIndex)
                            if (output != null && info.size > 0) {
                                val bytes = ByteArray(info.size)
                                output.position(info.offset)
                                output.limit(info.offset + info.size)
                                output.get(bytes)
                                samples += EncodedAudioSample(
                                    bytes = bytes,
                                    presentationTimeUs = info.presentationTimeUs,
                                    flags = info.flags,
                                )
                            }
                            codec.releaseOutputBuffer(outIndex, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputEos = true
                            }
                        }
                    }
                }
            }

            val finalFormat = outputFormat ?: return null
            return if (samples.isEmpty()) null else EncodedAudio(finalFormat, samples)
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
    }

    private companion object {
        const val ENCODE_TIMEOUT_NS = 300_000_000_000L
    }
}

package com.tkleisas.videoedit.media

import android.content.Context
import android.graphics.Color
import android.graphics.ImageFormat
import android.media.Image
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tkleisas.videoedit.domain.CanvasSpec
import com.tkleisas.videoedit.domain.Clip
import com.tkleisas.videoedit.domain.Fps
import com.tkleisas.videoedit.domain.MediaRef
import com.tkleisas.videoedit.domain.Micros
import com.tkleisas.videoedit.domain.Project
import com.tkleisas.videoedit.domain.Track
import com.tkleisas.videoedit.domain.TrackKind
import com.tkleisas.videoedit.domain.Transition
import com.tkleisas.videoedit.domain.TransitionKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class ExportOverlayTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun overlay_pixels_survive_main_transition_mp4() {
        assertOverlayPixels(ExportFormat.MP4)
    }

    @Test
    fun overlay_pixels_survive_main_transition_webm() {
        assertOverlayPixels(ExportFormat.WEBM)
    }

    private fun assertOverlayPixels(format: ExportFormat) = runBlocking {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val sources = listOf("red", "green", "blue").associateWith { color ->
            File(context.cacheDir, "overlay-$color.mp4").apply {
                assets.open("$color.mp4").use { input ->
                    outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        val output = File(context.cacheDir, "overlay-export.${format.extension}")
        var completed = false
        try {
            val project = overlayProject(sources)
            val result = VideoExporter(context).export(
                project = project,
                destination = Uri.fromFile(output),
                options = ExportOptions(
                    width = 128,
                    height = 128,
                    codec = ExportCodec.H264,
                    format = format,
                    fps = Fps(10, 1),
                ),
            )
            result.getOrThrow()
            assertBluePixel(output, 2, "$format before transition")
            assertBluePixel(output, 18, "$format after transition")
            completed = true
        } finally {
            if (completed) output.delete()
            sources.values.forEach(File::delete)
        }
    }

    private fun overlayProject(sources: Map<String, File>): Project {
        fun media(color: String) = MediaRef(
            uri = Uri.fromFile(sources.getValue(color)).toString(),
            displayName = color,
            duration = Micros(2_000_000L),
            width = 128,
            height = 128,
            fps = Fps(10, 1),
            hasAudio = false,
        )
        val first = Clip(
            id = "first",
            media = media("red"),
            sourceIn = Micros(1_000_000L),
            sourceOut = Micros(2_000_000L),
            start = Micros.ZERO,
        )
        val second = Clip(
            id = "second",
            media = media("green"),
            sourceIn = Micros.ZERO,
            sourceOut = Micros(1_000_000L),
            start = Micros(1_000_000L),
        )
        val overlay = Clip(
            id = "overlay",
            media = media("blue"),
            sourceIn = Micros.ZERO,
            sourceOut = Micros(2_000_000L),
            start = Micros.ZERO,
        )
        return Project(
            id = "overlay-export-test",
            name = "Overlay export test",
            canvas = CanvasSpec(128, 128),
            fps = Fps(10, 1),
            tracks = listOf(
                Track("v1", TrackKind.VIDEO, "V1", clips = listOf(first, second)),
                Track("v2", TrackKind.VIDEO, "V2", clips = listOf(overlay)),
            ),
            transitions = listOf(
                Transition(
                    id = "transition",
                    fromClipId = first.id,
                    toClipId = second.id,
                    kind = TransitionKind.CROSSFADE,
                    duration = Micros(400_000L),
                ),
            ),
        )
    }

    private fun assertBluePixel(file: File, frameIndex: Int, label: String) {
        if (file.extension == "mp4") {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                val frame = checkNotNull(
                    retriever.getFrameAtTime(
                        frameIndex * 100_000L,
                        MediaMetadataRetriever.OPTION_CLOSEST,
                    ),
                ) { "$label: no decoded frame" }
                val color = frame.getPixel(frame.width / 2, frame.height / 2)
                frame.recycle()
                assertBlue(color, label)
                return
            } finally {
                retriever.release()
            }
        }

        val extractor = MediaExtractor()
        val images = LinkedBlockingQueue<Image>()
        var reader: ImageReader? = null
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var format: MediaFormat? = null
            for (track in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(track)
                if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    extractor.selectTrack(track)
                    format = candidate
                    break
                }
            }
            val input = checkNotNull(format) { "$label: no video track" }
            val imageReader = ImageReader.newInstance(
                input.getInteger(MediaFormat.KEY_WIDTH),
                input.getInteger(MediaFormat.KEY_HEIGHT),
                ImageFormat.YUV_420_888,
                2,
            )
            reader = imageReader
            imageReader.setOnImageAvailableListener({ source ->
                source.acquireLatestImage()?.let(images::offer)
            }, Handler(Looper.getMainLooper()))

            val decoder = MediaCodec.createDecoderByType(
                input.getString(MediaFormat.KEY_MIME)!!,
            )
            codec = decoder
            decoder.configure(input, imageReader.surface, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var inputEos = false
            var outputEos = false
            var decodedIndex = 0
            var iterations = 0
            while (!outputEos && iterations++ < 1_000) {
                if (!inputEos) {
                    val inputIndex = decoder.dequeueInputBuffer(10_000L)
                    if (inputIndex >= 0) {
                        val buffer = checkNotNull(decoder.getInputBuffer(inputIndex))
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputEos = true
                        } else {
                            decoder.queueInputBuffer(
                                inputIndex,
                                0,
                                size,
                                extractor.sampleTime,
                                0,
                            )
                            extractor.advance()
                        }
                    }
                }

                val outputIndex = decoder.dequeueOutputBuffer(info, 10_000L)
                if (outputIndex < 0) continue
                outputEos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                decoder.releaseOutputBuffer(outputIndex, true)
                if (outputEos) break

                val image = images.poll(5, TimeUnit.SECONDS)
                checkNotNull(image) { "$label: no image for decoded frame $decodedIndex" }
                if (decodedIndex == frameIndex) {
                    val color = centerColor(image)
                    image.close()
                    assertBlue(color, label)
                    return
                }
                image.close()
                decodedIndex++
            }
            error("$label: decoded only $decodedIndex frames")
        } finally {
            images.forEach(Image::close)
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            reader?.close()
            extractor.release()
        }
    }

    private fun assertBlue(color: Int, label: String) {
        assertTrue(
            "$label: expected blue overlay, got ${Integer.toHexString(color)}",
            Color.blue(color) > 150 && Color.red(color) < 100 && Color.green(color) < 100,
        )
    }

    private fun centerColor(image: Image): Int {
        fun sample(planeIndex: Int, x: Int, y: Int): Int {
            val plane = image.planes[planeIndex]
            val offset = y * plane.rowStride + x * plane.pixelStride
            return plane.buffer.get(offset).toInt() and 0xFF
        }

        val x = image.width / 2
        val y = image.height / 2
        val luma = sample(0, x, y)
        val chromaBlue = sample(1, x / 2, y / 2)
        val chromaRed = sample(2, x / 2, y / 2)
        val red = (luma + 1.402f * (chromaRed - 128)).roundToInt().coerceIn(0, 255)
        val green = (
            luma - 0.344136f * (chromaBlue - 128) - 0.714136f * (chromaRed - 128)
            ).roundToInt().coerceIn(0, 255)
        val blue = (luma + 1.772f * (chromaBlue - 128)).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
    }
}

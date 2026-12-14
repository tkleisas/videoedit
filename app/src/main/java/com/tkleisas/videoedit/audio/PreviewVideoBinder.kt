package com.tkleisas.videoedit.audio

import android.content.Context
import android.net.Uri
import com.tkleisas.videoedit.domain.RenderLayer
import com.tkleisas.videoedit.engine.PreviewEngine
import com.tkleisas.videoedit.media.MediaFdOpener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Binds up to two render-plan video layers to the native preview engine.
 * Sources are opened only when the clip/media key changes; transport values
 * are pushed every frame.
 */
class PreviewVideoBinder(private val context: Context) {

    private val opener = MediaFdOpener(context)
    private var keyA: String? = null
    private var keyB: String? = null

    suspend fun bind(engine: PreviewEngine, layers: List<RenderLayer>) {
        bindLayer(engine, layers.getOrNull(0), index = 0)
        bindLayer(engine, layers.getOrNull(1), index = 1)
    }

    fun update(engine: PreviewEngine, layers: List<RenderLayer>, opacities: List<Float>) {
        layers.getOrNull(0)?.let { layer ->
            engine.setSourceTimeMicros(layer.sourceUs)
            engine.setVideoTransform(
                layer.transform.scale,
                layer.transform.rotationDegrees,
                layer.transform.translateX,
                layer.transform.translateY,
            )
            engine.setVideoOpacity(opacities.getOrElse(0) { 1f })
            engine.setVideoHdrKind(layer.media.effectiveHdrKind.ordinal)
        }
        layers.getOrNull(1)?.let { layer ->
            engine.setSourceTimeBMicros(layer.sourceUs)
            engine.setVideoTransformB(
                layer.transform.scale,
                layer.transform.rotationDegrees,
                layer.transform.translateX,
                layer.transform.translateY,
            )
            engine.setVideoOpacityB(opacities.getOrElse(1) { 1f })
            engine.setVideoHdrKindB(layer.media.effectiveHdrKind.ordinal)
        }
    }

    fun clear(engine: PreviewEngine) {
        engine.clearVideoSource()
        engine.clearVideoSourceB()
        keyA = null
        keyB = null
    }

    private suspend fun bindLayer(engine: PreviewEngine, layer: RenderLayer?, index: Int) {
        val currentKey = if (index == 0) keyA else keyB
        val sourceUri = layer?.media?.proxyUri
            ?.takeIf { it.startsWith("file://") && File(it.removePrefix("file://")).isFile }
            ?: layer?.media?.uri
        if (layer == null || sourceUri == null || !isSupported(sourceUri)) {
            if (index == 0) {
                engine.clearVideoSource()
                keyA = null
            } else {
                engine.clearVideoSourceB()
                keyB = null
            }
            return
        }

        val key = "${layer.clipId}|$sourceUri"
        if (key == currentKey) return

        val opened = withContext(Dispatchers.IO + NonCancellable) {
            runCatching { opener.open(Uri.parse(sourceUri)) }.getOrNull()
        } ?: run {
            if (index == 0) {
                engine.clearVideoSource()
                keyA = null
            } else {
                engine.clearVideoSourceB()
                keyB = null
            }
            return
        }

        val accepted = if (index == 0) {
            engine.setVideoSource(
                fd = opened.fd,
                offset = opened.offset,
                length = opened.length,
                aspect = layer.media.displayAspectRatio,
                sourceTimeUs = layer.sourceUs,
            )
        } else {
            engine.setVideoSourceB(
                fd = opened.fd,
                offset = opened.offset,
                length = opened.length,
                aspect = layer.media.displayAspectRatio,
                sourceTimeUs = layer.sourceUs,
            )
        }
        if (accepted) {
            if (index == 0) keyA = key else keyB = key
        } else {
            if (index == 0) keyA = null else keyB = null
        }
    }

    private fun isSupported(uri: String): Boolean =
        uri.startsWith("content://") || uri.startsWith("file://")
}

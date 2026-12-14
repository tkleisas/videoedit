package com.tkleisas.videoedit.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import com.tkleisas.videoedit.domain.AudioLayer

/**
 * Pragmatic preview audio for the MVP: one MediaPlayer per active audio layer
 * (video clip audio and music clips), mixed by the OS. It is deliberately
 * separate from the native video clock; export audio will share a mixdown
 * pipeline instead of this adapter.
 */
class PreviewAudioEngine(private val context: Context) {

    private data class Entry(
        val player: MediaPlayer,
        var prepared: Boolean = false,
        var started: Boolean = false,
        var initialSourceUs: Long = 0,
    )

    private val entries = mutableMapOf<String, Entry>()

    fun sync(layers: List<AudioLayer>, playing: Boolean, forceSeek: Boolean) {
        val activeIds = layers.map { it.clipId }.toSet()
        entries.keys.filter { it !in activeIds }.forEach { id ->
            entries.remove(id)?.player?.release()
        }

        for (layer in layers) {
            if (!layer.media.uri.startsWith("content://") && !layer.media.uri.startsWith("file://")) {
                continue
            }
            val entry = entries[layer.clipId] ?: createEntry(layer) ?: continue
            entry.initialSourceUs = layer.sourceUs
            entry.player.setVolume(layer.gain.coerceIn(0f, 1f), layer.gain.coerceIn(0f, 1f))

            if (!entry.prepared) {
                entry.started = playing
                continue
            }
            if (!playing) {
                if (entry.player.isPlaying) entry.player.pause()
                if (forceSeek || !entry.started) {
                    seek(entry, layer.sourceUs)
                }
                entry.started = false
            } else if (!entry.started || forceSeek) {
                seek(entry, layer.sourceUs)
                entry.player.start()
                entry.started = true
                Log.i(TAG, "start ${layer.clipId} at ${layer.sourceUs} us gain=${layer.gain}")
            }
        }
    }

    fun release() {
        entries.values.forEach { entry -> runCatching { entry.player.release() } }
        entries.clear()
    }

    private fun createEntry(layer: AudioLayer): Entry? {
        return runCatching {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val player = MediaPlayer().apply {
                setAudioAttributes(attributes)
                setDataSource(context, Uri.parse(layer.media.uri))
            }
            val entry = Entry(player = player, initialSourceUs = layer.sourceUs)
            player.setOnPreparedListener {
                entry.prepared = true
                Log.i(TAG, "prepared ${layer.clipId} duration=${player.duration} ms")
                seek(entry, entry.initialSourceUs)
                if (entry.started) {
                    runCatching { player.start() }
                    Log.i(TAG, "start on prepared ${layer.clipId}")
                }
            }
            player.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "audio layer failed what=$what extra=$extra")
                entries.remove(layer.clipId)?.player?.release()
                true
            }
            player.prepareAsync()
            entries[layer.clipId] = entry
            Log.i(TAG, "create ${layer.clipId} uri=${layer.media.uri}")
            entry
        }.onFailure { error ->
            Log.w(TAG, "create failed ${layer.clipId}: ${error.message}")
        }.getOrNull()
    }

    private fun seek(entry: Entry, sourceUs: Long) {
        runCatching {
            entry.player.seekTo((sourceUs / 1_000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
        }
    }

    private companion object {
        const val TAG = "VideoEditAudio"
    }
}

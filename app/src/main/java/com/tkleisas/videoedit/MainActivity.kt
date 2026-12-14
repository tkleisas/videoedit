package com.tkleisas.videoedit

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tkleisas.videoedit.data.DemoProject
import com.tkleisas.videoedit.domain.ProjectStore
import com.tkleisas.videoedit.settings.SettingsStore
import com.tkleisas.videoedit.ui.EditorScreen
import com.tkleisas.videoedit.ui.EditorState
import com.tkleisas.videoedit.ui.VideoEditTheme
import java.io.File

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) probeVideoCodecs()
        enableEdgeToEdge()
        setContent {
            VideoEditTheme {
                val store = remember {
                    ProjectStore(File(filesDir, "projects"))
                }
                val initialProject = remember {
                    store.loadMostRecent() ?: DemoProject.create()
                }
                val state = remember { EditorState(initialProject) }
                val settingsStore = remember { SettingsStore(this@MainActivity) }
                var settings by remember { mutableStateOf(settingsStore.load()) }
                EditorScreen(
                    state = state,
                    projectStore = store,
                    settings = settings,
                    onSettingsChange = { updated ->
                        settings = updated
                        settingsStore.save(updated)
                    },
                )
            }
        }
    }

    /** Debug-only codec capabilities probe; useful for HDR/10-bit triage. */
    private fun probeVideoCodecs() {
        runCatching {
            val list = MediaCodecList(MediaCodecList.ALL_CODECS)
            list.codecInfos
                .filter { !it.isEncoder && it.supportedTypes.any { t -> t.startsWith("video/") } }
                .forEach { info ->
                    val profiles = if (MediaFormat.MIMETYPE_VIDEO_HEVC in info.supportedTypes) {
                        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC)
                            .profileLevels
                            .joinToString { "${it.profile}/${it.level}" }
                    } else {
                        ""
                    }
                    Log.i(
                        "VideoEditCodec",
                        "decoder ${info.name} hw=${info.isHardwareAccelerated} " +
                            "types=${info.supportedTypes.joinToString()} hevcProfiles=$profiles",
                    )
                }
            list.codecInfos
                .filter { it.isEncoder }
                .forEach { info ->
                    Log.i(
                        "VideoEditCodec",
                        "encoder ${info.name} hw=${info.isHardwareAccelerated} " +
                            "types=${info.supportedTypes.joinToString()}",
                    )
                }
            for (mime in listOf("video/x-vp9", "audio/opus", "video/av01")) {
                val available = runCatching {
                    MediaCodec.createEncoderByType(mime).release()
                    true
                }.getOrDefault(false)
                Log.i("VideoEditCodec", "encoder available $mime=$available")
            }
            val hevcFormat = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_HEVC,
                1280,
                720,
            ).apply {
                setInteger(
                    MediaFormat.KEY_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10,
                )
                setInteger(
                    MediaFormat.KEY_LEVEL,
                    MediaCodecInfo.CodecProfileLevel.HEVCMainTierLevel4,
                )
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                )
            }
            val hevc10 = runCatching {
                MediaCodecList(MediaCodecList.ALL_CODECS)
                    .findDecoderForFormat(hevcFormat)
            }.getOrElse { "none (${it.message})" }
            Log.i("VideoEditCodec", "HEVC Main10 surface decoder: $hevc10")
        }.onFailure { Log.w("VideoEditCodec", "probe failed: ${it.message}") }
    }
}

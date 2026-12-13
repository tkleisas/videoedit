package com.tkleisas.videoedit.domain

import kotlinx.serialization.Serializable
import java.util.UUID

/** Transfer/primaries of a source; [SDR] is the normal case. */
@Serializable
enum class HdrKind { SDR, PQ, HLG, BT2020 }

/** Metadata for a video or audio asset referenced by a project. */
@Serializable
data class MediaRef(
    val uri: String,
    val displayName: String,
    val duration: Micros,
    val width: Int = 0,
    val height: Int = 0,
    val rotationDegrees: Int = 0,
    val fps: Fps? = null,
    val hasAudio: Boolean = true,
    /** Optional low-resolution editing proxy; export always uses [uri]. */
    val proxyUri: String? = null,
    /** HDR/wide-gamut source; native rendering tone-maps it to SDR. */
    val isHdr: Boolean = false,
    /** Transfer/primaries; old projects only have [isHdr], treated as PQ. */
    val hdrKind: HdrKind = HdrKind.SDR,
) {
    val effectiveHdrKind: HdrKind
        get() = when {
            hdrKind != HdrKind.SDR -> hdrKind
            isHdr -> HdrKind.PQ
            else -> HdrKind.SDR
        }

    /** Aspect after rotation metadata; 16:9 when dimensions are unknown. */
    val displayAspectRatio: Float
        get() = when {
            width <= 0 || height <= 0 -> 16f / 9f
            rotationDegrees % 180 == 90 -> height.toFloat() / width.toFloat()
            else -> width.toFloat() / height.toFloat()
        }
}

@Serializable
enum class TrackKind { VIDEO, AUDIO, SUBTITLE }

@Serializable
data class Transform(
    val scale: Float = 1f,
    val translateX: Float = 0f,
    val translateY: Float = 0f,
    val rotationDegrees: Float = 0f,
)

/**
 * A clip placed on a track. Times are in timeline microseconds; [sourceIn] and
 * [sourceOut] select the media range. Speed is applied to the source range.
 */
@Serializable
data class Clip(
    val id: String,
    val media: MediaRef,
    val sourceIn: Micros,
    val sourceOut: Micros,
    val start: Micros,
    val speed: Double = 1.0,
    val volume: Float = 1f,
    val fadeIn: Micros = Micros.ZERO,
    val fadeOut: Micros = Micros.ZERO,
    val transform: Transform = Transform(),
) {
    init {
        require(sourceOut > sourceIn) { "Clip source range must be non-empty" }
        require(speed > 0.0) { "Clip speed must be positive" }
        require(start >= Micros.ZERO) { "Clip start must be non-negative" }
    }

    val duration: Micros
        get() = Micros(((sourceOut.value - sourceIn.value) / speed).toLong())

    val end: Micros get() = start + duration
}

@Serializable
enum class TransitionKind {
    CROSSFADE,
    DIP_TO_BLACK,
    DIP_TO_WHITE,
    WIPE_LEFT,
    WIPE_RIGHT,
    SLIDE_LEFT,
    SLIDE_RIGHT,
}

/**
 * A transition between two adjacent clips. The duration consumes handles from
 * both clips; validation happens at render-plan build time.
 */
@Serializable
data class Transition(
    val id: String,
    val fromClipId: String,
    val toClipId: String,
    val kind: TransitionKind,
    val duration: Micros,
) {
    init {
        require(duration > Micros.ZERO) { "Transition duration must be positive" }
    }
}

@Serializable
data class SubtitleStyle(
    val fontFamily: String = "sans-serif",
    val fontSizeSp: Float = 28f,
    val colorArgb: Long = 0xFFFFFFFF,
    val outlineColorArgb: Long = 0xFF000000,
    val outlineWidth: Float = 2f,
    val backgroundColorArgb: Long = 0x00000000,
    val alignment: String = "bottom-center",
)

@Serializable
data class SubtitleCue(
    val id: String,
    val start: Micros,
    val end: Micros,
    val text: String,
    val style: SubtitleStyle = SubtitleStyle(),
) {
    init {
        require(end > start) { "Subtitle cue must be non-empty" }
    }
}

@Serializable
data class Track(
    val id: String,
    val kind: TrackKind,
    val name: String,
    val muted: Boolean = false,
    val hidden: Boolean = false,
    val clips: List<Clip> = emptyList(),
    val cues: List<SubtitleCue> = emptyList(),
) {
    val end: Micros
        get() = when (kind) {
            TrackKind.SUBTITLE -> cues.maxOfOrNull { it.end } ?: Micros.ZERO
            else -> clips.maxOfOrNull { it.end } ?: Micros.ZERO
        }
}

/**
 * The persisted edit. Media is referenced by URI and never copied into the
 * project file. Schema changes must bump [schemaVersion] and provide a
 * migration.
 */
@Serializable
data class Project(
    val schemaVersion: Int = 1,
    val id: String,
    val name: String,
    val canvas: CanvasSpec = CanvasSpec.Landscape1080p,
    val fps: Fps = Fps(30, 1),
    val tracks: List<Track>,
    val transitions: List<Transition> = emptyList(),
    val modifiedAtEpochMs: Long = 0L,
) {
    companion object {
        fun empty(name: String): Project = Project(
            id = UUID.randomUUID().toString(),
            name = name,
            tracks = listOf(
                Track(UUID.randomUUID().toString(), TrackKind.VIDEO, "V1"),
                Track(UUID.randomUUID().toString(), TrackKind.AUDIO, "A1"),
                Track(UUID.randomUUID().toString(), TrackKind.SUBTITLE, "S1"),
            ),
        )
    }
}

package com.tkleisas.videoedit.data

import com.tkleisas.videoedit.domain.CanvasSpec
import com.tkleisas.videoedit.domain.Clip
import com.tkleisas.videoedit.domain.Fps
import com.tkleisas.videoedit.domain.MediaRef
import com.tkleisas.videoedit.domain.Micros
import com.tkleisas.videoedit.domain.Project
import com.tkleisas.videoedit.domain.SubtitleCue
import com.tkleisas.videoedit.domain.SubtitleStyle
import com.tkleisas.videoedit.domain.Track
import com.tkleisas.videoedit.domain.TrackKind
import com.tkleisas.videoedit.domain.Transition
import com.tkleisas.videoedit.domain.TransitionKind

/**
 * A synthetic project so the shell, jog and timeline can be exercised before
 * the media import and decode paths land. Media URIs are demo:// and are never
 * opened by the engine yet.
 */
object DemoProject {

    private fun media(name: String, seconds: Double, hasAudio: Boolean = true) = MediaRef(
        uri = "demo://${name.lowercase().replace(' ', '-')}",
        displayName = name,
        duration = Micros.ofSeconds(30.0),
        width = 1920,
        height = 1080,
        rotationDegrees = 0,
        fps = Fps(30, 1),
        hasAudio = hasAudio,
    )

    private fun videoClip(id: String, name: String, startSeconds: Double, seconds: Double): Clip {
        val source = media(name, seconds)
        return Clip(
            id = id,
            media = source,
            sourceIn = Micros.ZERO,
            sourceOut = Micros.ofSeconds(seconds),
            start = Micros.ofSeconds(startSeconds),
        )
    }

    fun create(): Project {
        val videoTrackId = "track-v1"
        val audioTrackId = "track-a1"
        val subtitleTrackId = "track-s1"

        val opening = videoClip("clip-opening", "Opening", 0.0, 4.0)
        val market = videoClip("clip-market", "Market", 4.0, 4.0)
        val sunset = videoClip("clip-sunset", "Sunset", 8.0, 4.0)

        val music = Clip(
            id = "clip-music",
            media = media("Music bed", 30.0),
            sourceIn = Micros.ZERO,
            sourceOut = Micros.ofSeconds(12.0),
            start = Micros.ZERO,
            volume = 0.7f,
            fadeIn = Micros.ofSeconds(0.4),
            fadeOut = Micros.ofSeconds(0.8),
        )

        val subtitleStyle = SubtitleStyle(fontSizeSp = 26f)
        val cues = listOf(
            SubtitleCue(
                id = "cue-1",
                start = Micros.ofSeconds(0.6),
                end = Micros.ofSeconds(3.4),
                text = "A jog dial, not a scrollbar.",
                style = subtitleStyle,
            ),
            SubtitleCue(
                id = "cue-2",
                start = Micros.ofSeconds(4.2),
                end = Micros.ofSeconds(8.0),
                text = "Cut, trim, scrub — on device.",
                style = subtitleStyle,
            ),
            SubtitleCue(
                id = "cue-3",
                start = Micros.ofSeconds(8.6),
                end = Micros.ofSeconds(11.4),
                text = "Rendered by the native GL engine.",
                style = subtitleStyle,
            ),
        )

        return Project(
            id = "demo-project",
            name = "Demo Timeline",
            canvas = CanvasSpec.Landscape1080p,
            fps = Fps(30, 1),
            tracks = listOf(
                Track(videoTrackId, TrackKind.VIDEO, "V1", clips = listOf(opening, market, sunset)),
                Track(audioTrackId, TrackKind.AUDIO, "A1", clips = listOf(music)),
                Track(subtitleTrackId, TrackKind.SUBTITLE, "S1", cues = cues),
            ),
            transitions = listOf(
                Transition(
                    id = "x1",
                    fromClipId = opening.id,
                    toClipId = market.id,
                    kind = TransitionKind.CROSSFADE,
                    duration = Micros.ofSeconds(0.5),
                ),
                Transition(
                    id = "x2",
                    fromClipId = market.id,
                    toClipId = sunset.id,
                    kind = TransitionKind.CROSSFADE,
                    duration = Micros.ofSeconds(0.5),
                ),
            ),
            modifiedAtEpochMs = System.currentTimeMillis(),
        )
    }
}

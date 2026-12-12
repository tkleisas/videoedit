package com.tkleisas.videoedit.domain

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class SerializationTest {

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    @Test
    fun project_round_trips_with_value_class_time() {
        val base = Project.empty("roundtrip")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val audio = base.firstTrack(TrackKind.AUDIO)!!
        val subtitle = base.firstTrack(TrackKind.SUBTITLE)!!

        val media = MediaRef(
            uri = "content://media/1",
            displayName = "Clip.mp4",
            duration = Micros.ofSeconds(30.0),
            width = 3840,
            height = 2160,
            rotationDegrees = 90,
            fps = Fps(30_000, 1_001),
        )
        val clip = Clip(
            id = "clip",
            media = media,
            sourceIn = Micros.ofMillis(500),
            sourceOut = Micros.ofSeconds(4.5),
            start = Micros.ofSeconds(1.0),
            speed = 1.25,
            volume = 0.8f,
            fadeIn = Micros.ofMillis(200),
            fadeOut = Micros.ofMillis(300),
            transform = Transform(scale = 1.1f, rotationDegrees = 3f),
        )
        val cue = SubtitleCue(
            id = "cue",
            start = Micros.ofSeconds(1.5),
            end = Micros.ofSeconds(3.0),
            text = "Hello",
            style = SubtitleStyle(fontSizeSp = 24f, colorArgb = 0xFFFF0000),
        )
        val project = base.copy(
            canvas = CanvasSpec.Portrait1080p,
            tracks = listOf(
                video.copy(clips = listOf(clip)),
                audio.copy(clips = listOf(clip.copy(id = "audio"))),
                subtitle.copy(cues = listOf(cue)),
            ),
            transitions = listOf(
                Transition(
                    id = "t",
                    fromClipId = "clip",
                    toClipId = "audio",
                    kind = TransitionKind.WIPE_LEFT,
                    duration = Micros.ofMillis(400),
                )
            ),
        )

        val encoded = json.encodeToString(Project.serializer(), project)
        val decoded = json.decodeFromString(Project.serializer(), encoded)

        assertEquals(project, decoded)
        assertEquals(1, decoded.schemaVersion)
        assertEquals(3840, decoded.firstTrack(TrackKind.VIDEO)!!.clips.single().media.width)
    }
}

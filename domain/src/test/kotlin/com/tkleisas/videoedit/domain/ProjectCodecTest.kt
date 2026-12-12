package com.tkleisas.videoedit.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProjectCodecTest {

    private val media = MediaRef(
        uri = "content://media/1",
        displayName = "clip.mp4",
        duration = Micros.ofSeconds(20.0),
        width = 1920,
        height = 1080,
    )

    private fun validProject(): Project {
        val base = Project.empty("codec")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val audio = base.firstTrack(TrackKind.AUDIO)!!
        val subtitle = base.firstTrack(TrackKind.SUBTITLE)!!
        val first = Clip(
            id = "a",
            media = media,
            sourceIn = Micros.ZERO,
            sourceOut = Micros.ofSeconds(4.0),
            start = Micros.ZERO,
        )
        val second = Clip(
            id = "b",
            media = media,
            sourceIn = Micros.ofSeconds(4.0),
            sourceOut = Micros.ofSeconds(8.0),
            start = Micros.ofSeconds(4.0),
        )
        return base.copy(
            tracks = listOf(
                video.copy(clips = listOf(first, second)),
                audio,
                subtitle.copy(
                    cues = listOf(
                        SubtitleCue(
                            id = "c",
                            start = Micros.ofSeconds(1.0),
                            end = Micros.ofSeconds(2.0),
                            text = "hello",
                        )
                    )
                ),
            ),
            transitions = listOf(
                Transition(
                    id = "t",
                    fromClipId = "a",
                    toClipId = "b",
                    kind = TransitionKind.CROSSFADE,
                    duration = Micros.ofMillis(500),
                )
            ),
        )
    }

    @Test
    fun round_trip_preserves_project() {
        val project = validProject()
        val decoded = ProjectCodec.decode(ProjectCodec.encode(project))
        assertEquals(project, decoded)
    }

    @Test
    fun newer_schema_is_rejected() {
        val encoded = ProjectCodec.encode(validProject())
            .replace("\"schemaVersion\": 1", "\"schemaVersion\": 99")
        val error = assertThrows(ProjectFormatException::class.java) {
            ProjectCodec.decode(encoded)
        }
        assert(error.message!!.contains("newer"))
    }

    @Test
    fun corrupt_json_is_rejected() {
        assertThrows(ProjectFormatException::class.java) {
            ProjectCodec.decode("{not json")
        }
    }

    @Test
    fun invalid_project_is_rejected_on_decode() {
        val project = validProject()
        val video = project.firstTrack(TrackKind.VIDEO)!!
        val overlapping = video.copy(
            clips = video.clips.map { clip ->
                if (clip.id == "b") clip.copy(start = Micros.ofSeconds(3.0)) else clip
            },
        )
        val encoded = ProjectCodec.encode(
            project.copy(tracks = project.tracks.map { if (it.id == video.id) overlapping else it }),
        )
        assertThrows(ProjectFormatException::class.java) {
            ProjectCodec.decode(encoded)
        }
    }

    @Test
    fun additive_unknown_fields_are_ignored() {
        val project = validProject()
        val encoded = ProjectCodec.encode(project)
        val root = Json.parseToJsonElement(encoded).jsonObject
        val extended = JsonObject(root + ("futureField" to JsonPrimitive("ok")))
        assertEquals(project, ProjectCodec.decode(extended.toString()))
    }
}

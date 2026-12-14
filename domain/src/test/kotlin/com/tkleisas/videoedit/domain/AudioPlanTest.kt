package com.tkleisas.videoedit.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPlanTest {

    private fun project(audio: Boolean = true, hasAudioTrack: Boolean = true): Project {
        val base = Project.empty("audio")
        return base.copy(
            tracks = base.tracks.map { track ->
                when (track.kind) {
                    TrackKind.VIDEO -> track.copy(
                        clips = listOf(
                            Clip(
                                id = "v",
                                media = MediaRef(
                                    uri = "content://v",
                                    displayName = "v",
                                    duration = Micros.ofSeconds(2.0),
                                    hasAudio = audio,
                                ),
                                sourceIn = Micros.ZERO,
                                sourceOut = Micros.ofSeconds(2.0),
                                start = Micros.ZERO,
                            ),
                        ),
                    )

                    TrackKind.AUDIO -> if (hasAudioTrack) {
                        track.copy(
                            clips = listOf(
                                Clip(
                                    id = "a",
                                    media = MediaRef(
                                        uri = "content://a",
                                        displayName = "a",
                                        duration = Micros.ofSeconds(2.0),
                                    ),
                                    sourceIn = Micros.ZERO,
                                    sourceOut = Micros.ofSeconds(2.0),
                                    start = Micros.ZERO,
                                ),
                            ),
                        )
                    } else {
                        track
                    }

                    TrackKind.SUBTITLE -> track
                }
            },
        )
    }

    @Test
    fun video_embedded_audio_counts() {
        assertTrue(project(audio = true, hasAudioTrack = false).hasAudibleAudio())
    }

    @Test
    fun silent_video_without_audio_track_is_not_audible() {
        assertFalse(project(audio = false, hasAudioTrack = false).hasAudibleAudio())
    }

    @Test
    fun muted_or_hidden_tracks_do_not_count() {
        val muted = project().copy(
            tracks = project().tracks.map { it.copy(muted = true) },
        )
        assertFalse(muted.hasAudibleAudio())
        val hidden = project().copy(
            tracks = project().tracks.map { it.copy(hidden = true) },
        )
        assertFalse(hidden.hasAudibleAudio())
    }
}

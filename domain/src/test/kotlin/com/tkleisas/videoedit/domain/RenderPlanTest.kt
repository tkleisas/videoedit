package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderPlanTest {

    private val media = MediaRef(
        uri = "content://demo",
        displayName = "demo.mp4",
        duration = Micros.ofSeconds(30.0),
        width = 1920,
        height = 1080,
    )

    private fun clip(
        id: String,
        start: Double,
        sourceIn: Double,
        sourceOut: Double,
        speed: Double = 1.0,
    ) = Clip(
        id = id,
        media = media,
        sourceIn = Micros.ofSeconds(sourceIn),
        sourceOut = Micros.ofSeconds(sourceOut),
        start = Micros.ofSeconds(start),
        speed = speed,
    )

    private fun project(): Project {
        val base = Project.empty("render")
        val videoTrack = base.firstTrack(TrackKind.VIDEO)!!
        val audioTrack = base.firstTrack(TrackKind.AUDIO)!!
        val subtitleTrack = base.firstTrack(TrackKind.SUBTITLE)!!

        val opening = clip("opening", 0.0, 0.0, 4.0)
        val market = clip("market", 4.0, 0.0, 4.0)
        val music = Clip(
            id = "music",
            media = media,
            sourceIn = Micros.ZERO,
            sourceOut = Micros.ofSeconds(12.0),
            start = Micros.ZERO,
            volume = 0.8f,
            fadeIn = Micros.ofSeconds(2.0),
            fadeOut = Micros.ofSeconds(2.0),
        )
        return base.copy(
            tracks = listOf(
                videoTrack.copy(clips = listOf(opening, market)),
                audioTrack.copy(clips = listOf(music)),
                subtitleTrack.copy(
                    cues = listOf(
                        SubtitleCue(
                            id = "cue",
                            start = Micros.ofSeconds(1.0),
                            end = Micros.ofSeconds(3.0),
                            text = "hello",
                        )
                    )
                ),
            ),
            transitions = listOf(
                Transition(
                    id = "x",
                    fromClipId = "opening",
                    toClipId = "market",
                    kind = TransitionKind.CROSSFADE,
                    duration = Micros.ofSeconds(1.0),
                )
            ),
        )
    }

    @Test
    fun ordinary_frame_has_one_layer_and_correct_source_time() {
        val plan = RenderPlanBuilder.at(project(), Micros.ofSeconds(1.5).value)
        assertEquals(1, plan.videoLayers.size)
        val layer = plan.videoLayers.single()
        assertEquals("opening", layer.clipId)
        assertEquals(Micros.ofSeconds(1.5).value, layer.sourceUs)
        assertEquals(1f, layer.opacity, 0.0001f)
        assertNull(plan.activeTransition)
    }

    @Test
    fun source_time_accounts_for_speed() {
        val base = Project.empty("speed")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val fast = Clip(
            id = "fast",
            media = media,
            sourceIn = Micros.ZERO,
            sourceOut = Micros.ofSeconds(10.0),
            start = Micros.ZERO,
            speed = 2.0,
        )
        val project = base.withTrack(video.copy(clips = listOf(fast)))
        val plan = RenderPlanBuilder.at(project, Micros.ofSeconds(1.0).value)
        assertEquals(Micros.ofSeconds(2.0).value, plan.videoLayers.single().sourceUs)
    }

    @Test
    fun transition_blends_both_layers_around_the_cut() {
        val atStart = RenderPlanBuilder.at(project(), Micros.ofSeconds(3.5).value)
        assertEquals(listOf("opening", "market"), atStart.videoLayers.map { it.clipId })
        assertEquals(1f, atStart.videoLayers[0].opacity, 0.0001f)
        assertEquals(0f, atStart.videoLayers[1].opacity, 0.0001f)
        assertEquals(0f, atStart.activeTransition!!.progress, 0.0001f)

        val middle = RenderPlanBuilder.at(project(), Micros.ofSeconds(4.0).value)
        assertNotNull(middle.activeTransition)
        assertEquals(0.5f, middle.activeTransition!!.progress, 0.0001f)
        assertEquals(0.5f, middle.videoLayers[0].opacity, 0.0001f)
        assertEquals(0.5f, middle.videoLayers[1].opacity, 0.0001f)
        // Transition layers consume available media handles around the cut.
        assertEquals(Micros.ofSeconds(4.0).value, middle.videoLayers[0].sourceUs)
        assertEquals(0L, middle.videoLayers[1].sourceUs)

        val beforeCut = RenderPlanBuilder.at(project(), Micros.ofSeconds(4.4).value)
        assertEquals(0.9f, beforeCut.activeTransition!!.progress, 0.1f)
        assertEquals(Micros.ofSeconds(0.4).value, beforeCut.videoLayers[1].sourceUs)
        assertEquals(Micros.ofSeconds(4.4).value, beforeCut.videoLayers[0].sourceUs)
    }

    @Test
    fun transition_audio_follows_clip_ranges_and_fades() {
        val before = RenderPlanBuilder.at(project(), Micros.ofSeconds(3.9).value)
        val outgoing = before.audioLayers.first { it.clipId == "opening" }
        assertEquals(0.6f, outgoing.gain, 0.001f)
        assertTrue(before.audioLayers.none { it.clipId == "market" })

        val atCut = RenderPlanBuilder.at(project(), Micros.ofSeconds(4.0).value)
        assertTrue(atCut.audioLayers.none { it.clipId == "opening" })
        assertEquals(0.5f, atCut.audioLayers.first { it.clipId == "market" }.gain, 0.001f)

        val after = RenderPlanBuilder.at(project(), Micros.ofSeconds(4.2).value)
        assertTrue(after.audioLayers.none { it.clipId == "opening" })
        assertEquals(0.7f, after.audioLayers.first { it.clipId == "market" }.gain, 0.001f)
    }

    @Test
    fun overlay_reappears_after_the_main_transition() {
        val base = project()
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val overlay = Track(
            id = "v2",
            kind = TrackKind.VIDEO,
            name = "V2",
            clips = listOf(clip("pip", 3.5, 0.0, 4.0)),
        )
        val project = base.copy(
            tracks = base.tracks.toMutableList().apply {
                add(indexOf(video) + 1, overlay)
            },
        )

        val during = RenderPlanBuilder.at(project, Micros.ofSeconds(4.0).value)
        assertEquals(
            listOf("opening", "market"),
            during.videoLayers.take(2).map { it.clipId },
        )
        assertNotNull(during.activeTransition)

        val after = RenderPlanBuilder.at(project, Micros.ofSeconds(4.5).value)
        assertEquals(listOf("market", "pip"), after.videoLayers.map { it.clipId })
        assertNull(after.activeTransition)
    }

    @Test
    fun after_transition_only_incoming_clip_remains() {
        val plan = RenderPlanBuilder.at(project(), Micros.ofSeconds(4.5).value)
        val layer = plan.videoLayers.single()
        assertEquals("market", layer.clipId)
        assertEquals(Micros.ofSeconds(0.5).value, layer.sourceUs)
        assertNull(plan.activeTransition)
    }

    @Test
    fun gap_produces_no_video_layers() {
        val base = Project.empty("gap")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val shifted = base.withTrack(
            video.copy(clips = listOf(clip("a", 2.0, 0.0, 2.0))),
        )
        assertTrue(RenderPlanBuilder.at(shifted, Micros.ofSeconds(0.5).value).videoLayers.isEmpty())
    }

    @Test
    fun audio_gain_includes_volume_and_fades() {
        val project = project()
        assertEquals(0f, RenderPlanBuilder.at(project, 0L).audioLayers.first { it.clipId == "music" }.gain, 0.0001f)
        assertEquals(
            0.4f,
            RenderPlanBuilder.at(project, Micros.ofSeconds(1.0).value).audioLayers.first { it.clipId == "music" }.gain,
            0.0001f,
        )
        assertEquals(
            0.8f,
            RenderPlanBuilder.at(project, Micros.ofSeconds(6.0).value).audioLayers.first { it.clipId == "music" }.gain,
            0.0001f,
        )
        assertEquals(
            0.4f,
            RenderPlanBuilder.at(project, Micros.ofSeconds(11.0).value).audioLayers.first { it.clipId == "music" }.gain,
            0.0001f,
        )
    }

    @Test
    fun muted_audio_and_hidden_video_are_skipped() {
        val project = project()
        val muted = project.copy(
            tracks = project.tracks.map {
                when (it.kind) {
                    TrackKind.AUDIO -> it.copy(muted = true)
                    TrackKind.VIDEO -> it.copy(hidden = true)
                    else -> it
                }
            },
        )
        val plan = RenderPlanBuilder.at(muted, Micros.ofSeconds(1.0).value)
        assertTrue(plan.videoLayers.isEmpty())
        assertTrue(plan.audioLayers.isEmpty())
        assertEquals(1, plan.subtitles.size)
    }

    @Test
    fun subtitles_are_active_only_inside_their_cue() {
        val project = project()
        assertEquals(1, RenderPlanBuilder.at(project, Micros.ofSeconds(2.0).value).subtitles.size)
        assertTrue(RenderPlanBuilder.at(project, Micros.ofSeconds(3.0).value).subtitles.isEmpty())
    }

    @Test
    fun overlay_track_adds_a_second_transformable_layer() {
        val base = Project.empty("overlay")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val pip = clip("pip", 1.0, 0.0, 3.0).copy(
            transform = Transform(
                scale = 0.35f,
                translateX = 0.3f,
                translateY = 0.3f,
            ),
        )
        val overlay = Track(
            id = "v2",
            kind = TrackKind.VIDEO,
            name = "V2",
            clips = listOf(pip),
        )
        val project = base.copy(
            tracks = base.tracks.toMutableList().apply {
                add(indexOf(video) + 1, overlay)
            },
        ).withTrack(video.copy(clips = listOf(clip("base", 0.0, 0.0, 4.0))))

        val plan = RenderPlanBuilder.at(project, Micros.ofSeconds(2.0).value)
        assertEquals(listOf("base", "pip"), plan.videoLayers.map { it.clipId })
        assertEquals(0.35f, plan.videoLayers[1].transform.scale, 0.0001f)
        assertEquals(0.3f, plan.videoLayers[1].transform.translateX, 0.0001f)
        assertEquals(Micros.ofSeconds(1.0).value, plan.videoLayers[1].sourceUs)
        assertEquals(2, plan.audioLayers.size)
        assertEquals(Micros.ofSeconds(4.0), project.duration())
    }

    @Test
    fun at_frame_uses_rational_fps() {
        val project = project()
        val plan = RenderPlanBuilder.atFrame(project, 45)
        assertEquals(1_500_000L, plan.timeUs)
        assertEquals("opening", plan.videoLayers.single().clipId)
    }

    @Test
    fun non_adjacent_transition_is_ignored() {
        val project = project()
        val shifted = project.copy(
            tracks = project.tracks.map { track ->
                if (track.kind == TrackKind.VIDEO) {
                    track.copy(
                        clips = track.clips.map { clip ->
                            if (clip.id == "market") clip.copy(start = Micros.ofSeconds(5.0)) else clip
                        },
                    )
                } else {
                    track
                }
            },
        )
        val plan = RenderPlanBuilder.at(shifted, Micros.ofSeconds(4.0).value)
        assertNull(plan.activeTransition)
    }
}

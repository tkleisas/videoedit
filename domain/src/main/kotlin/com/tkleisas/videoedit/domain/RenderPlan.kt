package com.tkleisas.videoedit.domain

/** One video layer contributing to a frame, bottom-to-top in [RenderPlan.videoLayers]. */
data class RenderLayer(
    val clipId: String,
    val trackId: String,
    val trackIndex: Int,
    val media: MediaRef,
    val sourceUs: Long,
    val opacity: Float,
    val transform: Transform,
)

data class AudioLayer(
    val clipId: String,
    val trackId: String,
    val trackIndex: Int,
    val media: MediaRef,
    val sourceUs: Long,
    val gain: Float,
)

data class SubtitleLayer(
    val cueId: String,
    val trackId: String,
    val trackIndex: Int,
    val text: String,
    val style: SubtitleStyle,
    val opacity: Float = 1f,
)

data class ActiveTransition(
    val kind: TransitionKind,
    val fromClipId: String,
    val toClipId: String,
    /** 0 at the first transition frame, 1 at the frame before the cut lands. */
    val progress: Float,
)

/**
 * Everything needed to render or export one frame. Pure data: no Compose, no
 * Android, no decoder state. The native renderer consumes this shape through
 * JNI and the export path iterates it frame by frame.
 */
data class RenderPlan(
    val timeUs: Long,
    val canvas: CanvasSpec,
    val fps: Fps,
    val videoLayers: List<RenderLayer>,
    val audioLayers: List<AudioLayer>,
    val subtitles: List<SubtitleLayer>,
    val activeTransition: ActiveTransition? = null,
) {
    val hasVideo: Boolean get() = videoLayers.isNotEmpty()
    val hasAudio: Boolean get() = audioLayers.isNotEmpty()
    val hasSubtitles: Boolean get() = subtitles.isNotEmpty()
}

object RenderPlanBuilder {

    fun atFrame(project: Project, frame: Long): RenderPlan =
        at(project, project.fps.framesToMicros(frame).value)

    /**
     * Transitions are centred on the cut: the outgoing clip's tail blends
     * into the incoming clip's head over [duration]. Source times outside a
     * clip's range are clamped to its available media handles, providing real
     * preroll/extension without changing the clip's edit range.
     */
    fun at(project: Project, timeUs: Long): RenderPlan {
        val time = timeUs.coerceIn(0L, project.duration().value)
        val videoLayers = mutableListOf<RenderLayer>()
        val audioLayers = mutableListOf<AudioLayer>()
        val subtitles = mutableListOf<SubtitleLayer>()
        var activeTransition: ActiveTransition? = null

        project.tracks.forEachIndexed { trackIndex, track ->
            when (track.kind) {
                TrackKind.VIDEO -> {
                    if (track.hidden) return@forEachIndexed
                    val transition = activeTransition(project, track, time)
                    if (transition != null) {
                        val from = track.clips.first { it.id == transition.fromClipId }
                        val to = track.clips.first { it.id == transition.toClipId }
                        videoLayers += from.toLayer(
                            track,
                            trackIndex,
                            time,
                            1f - transition.progress,
                            allowHandles = true,
                        )
                        videoLayers += to.toLayer(
                            track,
                            trackIndex,
                            time,
                            transition.progress,
                            allowHandles = true,
                        )
                        // Audio follows the clips' real timeline ranges, not the
                        // video handle window: outgoing fades out before the cut,
                        // incoming fades in after it.
                        if (time >= from.start.value && time < from.end.value) {
                            from.toAudioLayer(track, trackIndex, time, 1f - transition.progress)
                                ?.let(audioLayers::add)
                        }
                        if (time >= to.start.value && time < to.end.value) {
                            to.toAudioLayer(track, trackIndex, time, transition.progress)
                                ?.let(audioLayers::add)
                        }
                        activeTransition = transition
                    } else {
                        track.clips
                            .filter { time >= it.start.value && time < it.end.value }
                            .forEach { clip ->
                                videoLayers += clip.toLayer(track, trackIndex, time, 1f)
                                clip.toAudioLayer(track, trackIndex, time, 1f)
                                    ?.let(audioLayers::add)
                            }
                    }
                }

                TrackKind.AUDIO -> {
                    if (track.muted) return@forEachIndexed
                    track.clips
                        .filter { time >= it.start.value && time < it.end.value }
                        .forEach { clip ->
                            audioLayers += AudioLayer(
                                clipId = clip.id,
                                trackId = track.id,
                                trackIndex = trackIndex,
                                media = clip.media,
                                sourceUs = sourceUs(clip, time),
                                gain = clip.volume * fadeGain(clip, time),
                            )
                        }
                }

                TrackKind.SUBTITLE -> {
                    if (track.hidden) return@forEachIndexed
                    track.cues
                        .filter { time >= it.start.value && time < it.end.value }
                        .forEach { cue ->
                            subtitles += SubtitleLayer(
                                cueId = cue.id,
                                trackId = track.id,
                                trackIndex = trackIndex,
                                text = cue.text,
                                style = cue.style,
                            )
                        }
                }
            }
        }

        return RenderPlan(
            timeUs = time,
            canvas = project.canvas,
            fps = project.fps,
            videoLayers = videoLayers,
            audioLayers = audioLayers,
            subtitles = subtitles,
            activeTransition = activeTransition,
        )
    }

    private fun activeTransition(
        project: Project,
        track: Track,
        timeUs: Long,
    ): ActiveTransition? {
        for (transition in project.transitions) {
            val from = track.clips.firstOrNull { it.id == transition.fromClipId } ?: continue
            val to = track.clips.firstOrNull { it.id == transition.toClipId } ?: continue
            val duration = transition.duration.value
            if (duration <= 0L) continue
            if (from.end != to.start) continue

            val start = to.start.value - duration / 2
            val end = start + duration
            if (timeUs < start || timeUs >= end) continue

            val progress = ((timeUs - start).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            return ActiveTransition(
                kind = transition.kind,
                fromClipId = from.id,
                toClipId = to.id,
                progress = progress,
            )
        }
        return null
    }

    private fun Clip.toAudioLayer(
        track: Track,
        trackIndex: Int,
        timeUs: Long,
        opacity: Float,
    ): AudioLayer? {
        if (!media.hasAudio) return null
        return AudioLayer(
            clipId = id,
            trackId = track.id,
            trackIndex = trackIndex,
            media = media,
            sourceUs = sourceUs(this, timeUs).coerceIn(sourceIn.value, sourceOut.value - 1),
            gain = volume * fadeGain(this, timeUs) * opacity,
        )
    }

    private fun Clip.toLayer(
        track: Track,
        trackIndex: Int,
        timeUs: Long,
        opacity: Float,
        allowHandles: Boolean = false,
    ): RenderLayer = RenderLayer(
        clipId = id,
        trackId = track.id,
        trackIndex = trackIndex,
        media = media,
        sourceUs = clampedSourceUs(this, timeUs, allowHandles),
        opacity = opacity.coerceIn(0f, 1f),
        transform = transform,
    )

    private fun sourceUs(clip: Clip, timeUs: Long): Long =
        clip.sourceIn.value +
            ((timeUs - clip.start.value).toDouble() * clip.speed).toLong()

    private fun clampedSourceUs(clip: Clip, timeUs: Long, allowHandles: Boolean): Long {
        val source = sourceUs(clip, timeUs)
        if (allowHandles) {
            val mediaEnd = (clip.media.duration.value - 1).coerceAtLeast(0L)
            return source.coerceIn(0L, mediaEnd)
        }
        val lastFrameUs = (clip.sourceOut.value - 1).coerceAtLeast(clip.sourceIn.value)
        return source.coerceIn(clip.sourceIn.value, lastFrameUs)
    }

    private fun fadeGain(clip: Clip, timeUs: Long): Float {
        val inGain = if (clip.fadeIn.value > 0L) {
            ((timeUs - clip.start.value).toFloat() / clip.fadeIn.value.toFloat())
                .coerceIn(0f, 1f)
        } else {
            1f
        }
        val outGain = if (clip.fadeOut.value > 0L) {
            ((clip.end.value - timeUs).toFloat() / clip.fadeOut.value.toFloat())
                .coerceIn(0f, 1f)
        } else {
            1f
        }
        return inGain * outGain
    }
}

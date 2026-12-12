package com.tkleisas.videoedit.domain

data class ProjectIssue(
    val path: String,
    val message: String,
)

/**
 * Structural validation for loaded and exported projects. Edit operations may
 * temporarily create invalid intermediate states (for example while dragging a
 * trim handle); validation runs at load/save/export boundaries.
 */
object ProjectValidator {

    fun issues(project: Project): List<ProjectIssue> {
        val issues = mutableListOf<ProjectIssue>()

        if (project.schemaVersion != ProjectCodec.CURRENT_SCHEMA_VERSION) {
            issues += ProjectIssue("schemaVersion", "unsupported schema ${project.schemaVersion}")
        }
        if (project.id.isBlank()) {
            issues += ProjectIssue("id", "blank project id")
        }
        if (project.name.isBlank()) {
            issues += ProjectIssue("name", "blank project name")
        }

        val trackIds = mutableSetOf<String>()
        val clipIds = mutableSetOf<String>()
        val cueIds = mutableSetOf<String>()

        project.tracks.forEachIndexed { trackIndex, track ->
            val trackPath = "tracks[$trackIndex]"
            if (track.id.isBlank()) {
                issues += ProjectIssue("$trackPath.id", "blank track id")
            } else if (!trackIds.add(track.id)) {
                issues += ProjectIssue("$trackPath.id", "duplicate track id ${track.id}")
            }
            if (track.name.isBlank()) {
                issues += ProjectIssue("$trackPath.name", "blank track name")
            }

            val sorted = track.clips.sortedBy { it.start.value }
            sorted.forEachIndexed { clipIndex, clip ->
                val clipPath = "$trackPath.clips[$clipIndex]"
                if (clip.id.isBlank()) {
                    issues += ProjectIssue("$clipPath.id", "blank clip id")
                } else if (!clipIds.add(clip.id)) {
                    issues += ProjectIssue("$clipPath.id", "duplicate clip id ${clip.id}")
                }
                if (clip.media.uri.isBlank()) {
                    issues += ProjectIssue("$clipPath.media.uri", "blank media uri")
                }
                if (clip.sourceOut > clip.media.duration) {
                    issues += ProjectIssue(
                        "$clipPath.sourceOut",
                        "source out ${clip.sourceOut.value} exceeds media ${clip.media.duration.value}",
                    )
                }
                if (clip.fadeIn > clip.duration || clip.fadeOut > clip.duration) {
                    issues += ProjectIssue("$clipPath.fades", "fade longer than clip")
                }
                if (clip.volume < 0f) {
                    issues += ProjectIssue("$clipPath.volume", "negative volume")
                }
            }

            sorted.zipWithNext().forEach { (previous, next) ->
                if (next.start < previous.end) {
                    issues += ProjectIssue(
                        "$trackPath",
                        "clips ${previous.id} and ${next.id} overlap",
                    )
                }
            }

            track.cues.forEachIndexed { cueIndex, cue ->
                val cuePath = "$trackPath.cues[$cueIndex]"
                if (cue.id.isBlank()) {
                    issues += ProjectIssue("$cuePath.id", "blank cue id")
                } else if (!cueIds.add(cue.id)) {
                    issues += ProjectIssue("$cuePath.id", "duplicate cue id ${cue.id}")
                }
                if (cue.text.isBlank()) {
                    issues += ProjectIssue("$cuePath.text", "blank subtitle text")
                }
            }
        }

        project.transitions.forEachIndexed { index, transition ->
            val path = "transitions[$index]"
            if (!clipIds.contains(transition.fromClipId)) {
                issues += ProjectIssue("$path.fromClipId", "missing clip ${transition.fromClipId}")
            }
            if (!clipIds.contains(transition.toClipId)) {
                issues += ProjectIssue("$path.toClipId", "missing clip ${transition.toClipId}")
            }
            val fromTrack = project.tracks.firstOrNull { track ->
                track.clips.any { it.id == transition.fromClipId }
            }
            val toTrack = project.tracks.firstOrNull { track ->
                track.clips.any { it.id == transition.toClipId }
            }
            if (fromTrack != null && toTrack != null && fromTrack.id != toTrack.id) {
                issues += ProjectIssue(path, "transition crosses tracks")
            }
            // Adjacency is deliberately not an error: trimming may open a gap,
            // and the render plan simply ignores a transition that no longer
            // has both clips touching.
        }

        return issues
    }

    fun requireValid(project: Project) {
        val issues = issues(project)
        if (issues.isNotEmpty()) {
            val summary = issues.take(5).joinToString("; ") { "${it.path}: ${it.message}" }
            throw ProjectFormatException("Invalid project: $summary")
        }
    }
}

package com.tkleisas.videoedit.domain

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class ProjectSummary(
    val id: String,
    val name: String,
    val modifiedAtEpochMs: Long,
    val duration: Micros,
    val clipCount: Int,
)

/**
 * Durable project storage. Writes go to a temporary file, are fsynced, then
 * atomically renamed. A crash leaves either the old or the new file, never a
 * truncated project.
 */
class ProjectStore(private val directory: File) {

    init {
        directory.mkdirs()
        require(directory.isDirectory) { "Project directory is not usable: $directory" }
    }

    fun save(project: Project) {
        requireValidId(project.id)
        ProjectValidator.requireValid(project)
        val target = fileFor(project.id)
        val temp = File(directory, "${project.id}.tmp")
        val bytes = ProjectCodec.encode(project).toByteArray(Charsets.UTF_8)

        FileOutputStream(temp).use { output ->
            output.write(bytes)
            output.fd.sync()
        }

        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    fun load(id: String): Project? {
        if (!isValidId(id)) return null
        val file = fileFor(id)
        if (!file.isFile) return null
        return ProjectCodec.decode(file.readText(Charsets.UTF_8))
    }

    fun loadOrNull(id: String): Project? = runCatching { load(id) }.getOrNull()

    fun rename(id: String, name: String, modifiedAtEpochMs: Long): Project? {
        require(name.isNotBlank()) { "Project name must not be blank" }
        val renamed = load(id)?.copy(
            name = name.trim(),
            modifiedAtEpochMs = modifiedAtEpochMs,
        ) ?: return null
        save(renamed)
        return renamed
    }

    fun duplicate(
        id: String,
        name: String,
        newId: String,
        modifiedAtEpochMs: Long,
    ): Project? {
        require(name.isNotBlank()) { "Project name must not be blank" }
        requireValidId(newId)
        require(!fileFor(newId).exists()) { "Project already exists: $newId" }
        val duplicated = load(id)?.copy(
            id = newId,
            name = name.trim(),
            modifiedAtEpochMs = modifiedAtEpochMs,
        ) ?: return null
        save(duplicated)
        return duplicated
    }

    fun loadMostRecent(): Project? =
        list().firstOrNull()?.let { summary -> loadOrNull(summary.id) }

    fun list(): List<ProjectSummary> {
        val files = directory.listFiles { file ->
            file.isFile && file.extension == "json"
        } ?: return emptyList()

        return files.mapNotNull { file ->
            @Suppress("TooGenericExceptionCaught")
            val project = runCatching {
                ProjectCodec.decode(file.readText(Charsets.UTF_8))
            }.getOrNull() ?: return@mapNotNull null
            ProjectSummary(
                id = project.id,
                name = project.name,
                modifiedAtEpochMs = project.modifiedAtEpochMs,
                duration = project.duration(),
                clipCount = project.tracks.sumOf { it.clips.size },
            )
        }.sortedByDescending { it.modifiedAtEpochMs }
    }

    fun delete(id: String): Boolean {
        if (!isValidId(id)) return false
        return fileFor(id).delete()
    }

    fun fileFor(id: String): File = File(directory, "$id.json")

    private fun requireValidId(id: String) {
        require(isValidId(id)) { "Invalid project id" }
    }

    private fun isValidId(id: String): Boolean =
        id.isNotBlank() && id.matches(Regex("[A-Za-z0-9._-]+"))
}

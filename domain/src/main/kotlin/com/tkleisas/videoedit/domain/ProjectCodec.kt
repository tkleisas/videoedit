package com.tkleisas.videoedit.domain

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ProjectFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Versioned project serialization. Decode is strict about newer schemas and
 * migrates older ones before validation. Unknown additive fields are ignored
 * so a newer writer can still be read by an older reader when safe.
 */
object ProjectCodec {

    const val CURRENT_SCHEMA_VERSION = 1

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(project: Project): String =
        json.encodeToString(Project.serializer(), project)

    fun decode(text: String): Project {
        val root = try {
            json.parseToJsonElement(text).jsonObject
        } catch (error: Exception) {
            throw ProjectFormatException("Project is not valid JSON", error)
        }

        val version = root["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 1
        if (version > CURRENT_SCHEMA_VERSION) {
            throw ProjectFormatException(
                "Project schema $version is newer than supported $CURRENT_SCHEMA_VERSION",
            )
        }
        if (version < 1) {
            throw ProjectFormatException("Invalid project schema $version")
        }

        val migrated = migrate(root, version)
        val project = try {
            json.decodeFromJsonElement(Project.serializer(), migrated)
        } catch (error: SerializationException) {
            throw ProjectFormatException("Project does not match schema $version", error)
        }

        ProjectValidator.requireValid(project)
        return project
    }

    /**
     * Add a branch per old schema. Each migration returns a document tagged
     * with the next version. Keeping migrations pure makes them testable.
     */
    private fun migrate(root: JsonObject, from: Int): JsonObject {
        val current = when (from) {
            1 -> root
            else -> throw ProjectFormatException("No migration from schema $from")
        }
        return JsonObject(current + ("schemaVersion" to JsonPrimitive(CURRENT_SCHEMA_VERSION)))
    }
}

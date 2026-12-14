package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProjectStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun project(id: String, name: String, modifiedAt: Long): Project {
        val base = Project.empty(name)
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val clip = Clip(
            id = "$id-clip",
            media = MediaRef(
                uri = "content://$id",
                displayName = "$name.mp4",
                duration = Micros.ofSeconds(10.0),
            ),
            sourceIn = Micros.ZERO,
            sourceOut = Micros.ofSeconds(4.0),
            start = Micros.ZERO,
        )
        return base.copy(
            id = id,
            name = name,
            tracks = base.tracks.map { if (it.id == video.id) video.copy(clips = listOf(clip)) else it },
            modifiedAtEpochMs = modifiedAt,
        )
    }

    @Test
    fun save_and_load_round_trip() {
        val store = ProjectStore(temporaryFolder.newFolder("projects"))
        val project = project("alpha", "Alpha", 100)
        store.save(project)
        assertEquals(project, store.load("alpha"))
        assertNull(store.load("missing"))
    }

    @Test
    fun list_is_newest_first_and_survives_corruption() {
        val store = ProjectStore(temporaryFolder.newFolder("projects"))
        store.save(project("alpha", "Alpha", 100))
        store.save(project("beta", "Beta", 300))
        File(store.fileFor("broken").parentFile, "broken.json").writeText("{oops")

        val list = store.list()
        assertEquals(listOf("beta", "alpha"), list.map { it.id })
        assertNull(store.loadOrNull("broken"))
        assertEquals("Beta", store.loadMostRecent()!!.name)
    }

    @Test
    fun save_replaces_atomically_and_leaves_no_temp_file() {
        val store = ProjectStore(temporaryFolder.newFolder("projects"))
        store.save(project("alpha", "Alpha", 100))
        store.save(project("alpha", "Alpha 2", 200))
        assertEquals("Alpha 2", store.load("alpha")!!.name)
        assertFalse(File(store.fileFor("alpha").parentFile, "alpha.tmp").exists())
    }

    @Test
    fun invalid_id_is_rejected() {
        val store = ProjectStore(temporaryFolder.newFolder("projects"))
        assertThrows(IllegalArgumentException::class.java) {
            store.save(project("../escape", "bad", 0))
        }
    }

    @Test
    fun delete_removes_project() {
        val store = ProjectStore(temporaryFolder.newFolder("projects"))
        store.save(project("alpha", "Alpha", 100))
        assertTrue(store.delete("alpha"))
        assertFalse(store.delete("alpha"))
        assertNull(store.load("alpha"))
    }

    @Test
    fun rename_updates_only_the_selected_project() {
        val store = ProjectStore(temporaryFolder.newFolder("projects"))
        store.save(project("alpha", "Alpha", 100))
        store.save(project("beta", "Beta", 200))

        val renamed = store.rename("alpha", "Alpha renamed", 300)

        assertEquals("Alpha renamed", renamed?.name)
        assertEquals("Alpha renamed", store.load("alpha")?.name)
        assertEquals("Beta", store.load("beta")?.name)
        assertEquals(300L, store.load("alpha")?.modifiedAtEpochMs)
    }

    @Test
    fun duplicate_creates_a_new_project_without_changing_the_original() {
        val store = ProjectStore(temporaryFolder.newFolder("projects"))
        val original = project("alpha", "Alpha", 100)
        store.save(original)

        val duplicated = store.duplicate("alpha", "Alpha copy", "copy", 400)

        assertEquals("copy", duplicated?.id)
        assertEquals(original, store.load("alpha"))
        assertEquals("Alpha copy", store.load("copy")?.name)
        assertEquals(original.tracks, store.load("copy")?.tracks)
    }

    @Test
    fun duplicate_does_not_overwrite_an_existing_project() {
        val store = ProjectStore(temporaryFolder.newFolder("projects"))
        store.save(project("alpha", "Alpha", 100))
        store.save(project("beta", "Beta", 200))

        assertThrows(IllegalArgumentException::class.java) {
            store.duplicate("alpha", "Replacement", "beta", 300)
        }
        assertEquals("Beta", store.load("beta")?.name)
    }

    @Test
    fun invalid_project_is_not_written() {
        val store = ProjectStore(temporaryFolder.newFolder("projects"))
        val base = project("alpha", "Alpha", 100)
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val duplicate = video.copy(clips = video.clips + video.clips.single())
        val invalid = base.copy(
            tracks = base.tracks.map { if (it.id == video.id) duplicate else it },
        )
        assertThrows(ProjectFormatException::class.java) { store.save(invalid) }
        assertFalse(store.fileFor("alpha").exists())
    }
}

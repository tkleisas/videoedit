package com.tkleisas.videoedit.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ThumbnailNamingTest {

    @Test
    fun same_uri_maps_to_same_stable_name() {
        val first = ThumbnailNaming.fileName("content://media/1")
        val second = ThumbnailNaming.fileName("content://media/1")
        assertEquals(first, second)
        assertEquals(36, first.length)
    }

    @Test
    fun different_uris_do_not_collide() {
        assertNotEquals(
            ThumbnailNaming.fileName("content://media/1"),
            ThumbnailNaming.fileName("content://media/2"),
        )
    }

    @Test
    fun temporary_files_are_unique_per_invocation() {
        val directory = Files.createTempDirectory("thumbnail-test").toFile()
        try {
            val output = File(directory, ThumbnailNaming.fileName("content://media/1"))
            val first = ThumbnailNaming.temporaryFile(directory, output)
            val second = ThumbnailNaming.temporaryFile(directory, output)
            assertNotEquals(first.name, second.name)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun eviction_considers_only_completed_jpegs() {
        val directory = Files.createTempDirectory("thumbnail-test").toFile()
        try {
            val output = File(directory, ThumbnailNaming.fileName("content://media/1"))
            val temp = ThumbnailNaming.temporaryFile(directory, output)
            assertTrue(ThumbnailNaming.isCacheFile(output))
            assertFalse(ThumbnailNaming.isCacheFile(temp))
        } finally {
            directory.deleteRecursively()
        }
    }
}

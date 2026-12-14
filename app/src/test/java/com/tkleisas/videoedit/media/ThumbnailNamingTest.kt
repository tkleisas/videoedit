package com.tkleisas.videoedit.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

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
}

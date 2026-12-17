package com.example.fragmject.feature.picture.model

import android.net.Uri
import com.example.fragmject.feature.picture.state.EditedUriResolver
import com.example.fragmject.feature.picture.utils.ColorUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PictureModelEdgeCaseTest {

    @Test
    fun `media item detects long and gif images and clones`() {
        val uri = Uri.parse("content://media/external/images/media/1")
        val longImage = MediaItem("long", uri, width = 10, height = 31, mimeType = "image/gif")
        val normal = MediaItem("normal", uri, width = 10, height = 30, mimeType = "image/png")

        assertTrue(longImage.longImage())
        assertFalse(normal.longImage())
        assertTrue(longImage.gifImage())
        assertTrue(MediaItem("g", uri, mimeType = "image/GIF").gifImage())
        assertFalse(normal.gifImage())

        val cloned = longImage.clone()
        assertEquals(longImage.name, cloned.name)
        assertEquals(longImage.uri, cloned.uri)
        assertEquals(longImage.width, cloned.width)
    }

    @Test
    fun `colorful palette is initialised with all entries`() {
        assertEquals(7, ColorUtils.colorful.size)
        assertTrue(ColorUtils.colorful.contains(0xFFFFFFFF.toInt()))
        assertTrue(ColorUtils.colorful.contains(0xFF000000.toInt()))
    }

    @Test
    fun `album and resolver self loop are safe`() {
        val album = Album("id", "name", Uri.parse("content://album/1"), "2")
        assertEquals("id", album.id)
        assertEquals("name", album.name)

        val resolver = EditedUriResolver()
        resolver.remember("same", "same")
        assertEquals("same", resolver.resolve("same"))
    }
}

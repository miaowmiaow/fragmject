package com.example.fragmject.feature.article.ui.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleWebStateTest {

    @Test
    fun `media controller opens and dismisses image dialog`() {
        val controller = WebMediaController()

        assertFalse(controller.showImageDialog)
        assertNull(controller.imageExtra)

        controller.onLongPressImage("https://example.com/a.jpg")
        assertTrue(controller.showImageDialog)
        assertEquals("https://example.com/a.jpg", controller.imageExtra)

        controller.dismissImageDialog()
        assertFalse(controller.showImageDialog)
    }

    @Test
    fun `web action state holds bookmark and inject flags`() {
        val state = WebActionState(bookmark = null, injectState = true)

        assertNull(state.bookmark)
        assertTrue(state.injectState)
    }
}

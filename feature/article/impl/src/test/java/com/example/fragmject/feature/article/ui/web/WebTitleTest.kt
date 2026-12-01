package com.example.fragmject.feature.article.ui.web

import org.junit.Assert.assertEquals
import org.junit.Test

/** 网页标题为空/空白时必须回退到 URL，不能把 "null" 写进标题与浏览历史。 */
class WebTitleTest {

    @Test
    fun `null or blank title falls back to url`() {
        val url = "https://www.wanandroid.com/"

        assertEquals(url, webDisplayTitle(null, url))
        assertEquals(url, webDisplayTitle("", url))
        assertEquals(url, webDisplayTitle("   ", url))
        assertEquals("文章标题", webDisplayTitle(" 文章标题 ", url))
    }
}

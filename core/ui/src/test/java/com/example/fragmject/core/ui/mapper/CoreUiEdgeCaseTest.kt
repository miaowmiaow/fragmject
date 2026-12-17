package com.example.fragmject.core.ui.mapper

import com.example.fragmject.core.model.Article
import com.example.fragmject.core.ui.R
import com.example.fragmject.core.ui.text.UiText
import com.example.fragmject.core.ui.text.resolve
import com.example.fragmject.core.ui.utils.AvatarUtils
import com.example.fragmject.core.ui.utils.dataOrEmpty
import com.example.fragmject.core.ui.utils.fromHtml
import com.example.fragmject.core.ui.utils.getScreenWidth
import com.example.fragmject.core.ui.components.FooterBadge
import com.example.fragmject.core.ui.utils.RefreshableUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CoreUiEdgeCaseTest {

    @Test
    fun `article maps to feed card state with defaults and labels`() {
        val article = Article(
            id = "1",
            title = "<b>标题</b>",
            desc = "<i>描述</i>",
            author = "alice",
            niceDate = "今天",
            userId = "9",
            link = "https://link",
            chapterId = "c1",
            chapterName = "章节",
            superChapterName = "父章节",
            envelopePic = "http://img.example.com/a.png",
            fresh = true,
            top = true,
            collect = true,
        )

        val state = article.toFeedCardUIState()

        assertEquals("1", state.id)
        assertEquals("标题", state.title)
        assertEquals("描述", state.desc)
        assertEquals("今天", state.date)
        assertEquals("c1", state.footerId)
        assertEquals("父章节·章节", state.footerText)
        assertEquals("https://img.example.com/a.png", state.coverUrl)
        assertEquals(listOf(FooterBadge("新"), FooterBadge("置顶")), state.footerBadges)
        assertTrue(state.selected)
        assertEquals("alice", state.displayName)
        assertEquals(AvatarUtils.avatarResIdBySeed("alice"), state.avatarResId)

        val overridden = article.toFeedCardUIState(
            selectedOverride = false,
            labels = ArticleFeedLabels(
                freshBadge = "NEW",
                topBadge = "TOP",
                anonymousName = "匿名者",
                upgradeCoverToHttps = false,
            ),
        )
        assertFalse(overridden.selected)
        assertEquals("http://img.example.com/a.png", overridden.coverUrl)
        assertEquals(listOf(FooterBadge("NEW"), FooterBadge("TOP")), overridden.footerBadges)
        val defaults = ArticleFeedLabels()
        assertEquals("新", defaults.freshBadge)
        assertEquals("置顶", defaults.topBadge)
        assertEquals("匿名", defaults.anonymousName)
        assertTrue(defaults.upgradeCoverToHttps)
    }

    @Test
    fun `blank author falls back to anonymous text and user id avatar seed`() {
        val state = Article(id = "2", userId = "7").toFeedCardUIState()

        assertEquals("匿名", state.displayName)
        assertEquals(AvatarUtils.avatarResId("7"), state.avatarResId)
        assertFalse(state.selected)
        assertTrue(state.footerBadges.isEmpty())
    }

    @Test
    fun `avatar utils handle numeric invalid and seed based ids`() {
        assertEquals(AvatarUtils.avatarResId("0"), R.mipmap.avatar_1_raster)
        assertEquals(AvatarUtils.avatarResId("2"), R.mipmap.avatar_3_raster)
        assertEquals(AvatarUtils.avatarResId("-1"), R.mipmap.avatar_2_raster)
        assertEquals(AvatarUtils.avatarResId("not-a-number"), R.mipmap.ic_launcher)
        assertEquals(AvatarUtils.avatarResId(1L), R.mipmap.avatar_2_raster)
        assertEquals(
            AvatarUtils.avatarResIdBySeed("alice"),
            AvatarUtils.avatarResIdBySeed("alice"),
        )
    }

    @Test
    fun `text utils resolve raw and resource values`() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals("<h1>x</h1>", fromHtml("&lt;h1&gt;x&lt;/h1&gt;"))
        assertEquals("ok", UiText.Raw("ok").resolve(context))
        assertEquals(
            context.getString(android.R.string.ok),
            UiText.res(android.R.string.ok).resolve(context),
        )
        assertEquals("hello", UiText.raw("hello").resolve(context))
        assertTrue(context.getScreenWidth() > 0)
    }

    @Test
    fun `refreshable state exposes data or empty`() {
        assertEquals(listOf(1), RefreshableUiState.Success(listOf(1)).dataOrEmpty())
        assertTrue(RefreshableUiState.Loading.dataOrEmpty<Int>().isEmpty())
        assertTrue(RefreshableUiState.Error("x").dataOrEmpty<Int>().isEmpty())
    }
}

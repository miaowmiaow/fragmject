package com.miaowmiaow.app.navigation

import androidx.navigation3.runtime.NavKey
import com.miaowmiaow.feature.article.ArticleWebNavKey
import com.miaowmiaow.feature.home.MainNavKey
import com.miaowmiaow.feature.picture.PictureSelectorNavKey
import com.miaowmiaow.feature.search.SearchNavKey
import com.miaowmiaow.feature.user.RankNavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `stableEntryContentKey`：单例 key 用类名、带参数 key 用结构化值 + 类名。
 *
 * 不依赖 kotlin-reflect（app 运行时不再声明），因此这里用纯 JVM JUnit 直接跑。
 */
class StableEntryContentKeyTest {

    @Test
    fun `singleton nav keys use stable class name`() {
        val cases: List<Pair<NavKey, String>> = listOf(
            MainNavKey to "com.miaowmiaow.feature.home.MainNavKey",
            RankNavKey to "com.miaowmiaow.feature.user.RankNavKey",
            PictureSelectorNavKey to "com.miaowmiaow.feature.picture.PictureSelectorNavKey",
        )
        cases.forEach { (key, expected) ->
            assertEquals(expected, stableEntryContentKey(key))
        }
    }

    @Test
    fun `parameterized nav keys are keyed by value and class name`() {
        val kotlin = stableEntryContentKey(SearchNavKey("kotlin"))
        val android = stableEntryContentKey(SearchNavKey("android"))

        assertNotEquals(kotlin, android)
        assertEquals(kotlin, stableEntryContentKey(SearchNavKey("kotlin")))
        assertTrue(kotlin.toString().contains("kotlin"))
        assertTrue(kotlin.toString().contains(SearchNavKey::class.qualifiedName!!))
        assertNotEquals(
            stableEntryContentKey(ArticleWebNavKey("https://a.example")),
            stableEntryContentKey(ArticleWebNavKey("https://b.example")),
        )
    }

    @Test
    fun `singleton and parameterized keys never collide`() {
        assertNotEquals(
            stableEntryContentKey(MainNavKey),
            stableEntryContentKey(SearchNavKey("MainNavKey")),
        )
    }
}

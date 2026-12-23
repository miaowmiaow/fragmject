package com.miaowmiaow.app.navigation

import com.miaowmiaow.feature.article.ArticleWebNavKey
import com.miaowmiaow.feature.home.MainNavKey
import com.miaowmiaow.feature.search.SearchNavKey
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkGuardTest {

    @Test
    fun `web deep link accepts http and https only`() {
        assertTrue(isAllowedDeepLinkTarget(ArticleWebNavKey("https://www.wanandroid.com/blog/show/2")))
        assertTrue(isAllowedDeepLinkTarget(ArticleWebNavKey("http://www.baidu.com")))
    }

    @Test
    fun `web deep link rejects unsafe or bundled targets`() {
        listOf(
            "javascript:alert(1)",
            "content://com.miaowmiaow.fragment.project.provider/x",
            "file:///data/data/com.miaowmiaow.fragment.project/databases/db",
            "file:///android_asset/privacy_policy.html",
            "",
        ).forEach { assertFalse("should reject: $it", isAllowedDeepLinkTarget(ArticleWebNavKey(it))) }
    }

    @Test
    fun `non web targets are not affected`() {
        assertTrue(isAllowedDeepLinkTarget(MainNavKey))
        assertTrue(isAllowedDeepLinkTarget(SearchNavKey("kotlin")))
    }
}

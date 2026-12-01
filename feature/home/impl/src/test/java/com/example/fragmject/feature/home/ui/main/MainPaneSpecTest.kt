package com.example.fragmject.feature.home.ui.main

import androidx.compose.foundation.lazy.LazyListState
import com.example.fragmject.core.model.HotKey
import com.example.fragmject.core.ui.components.BottomNavItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class MainPaneSpecTest {

    @Test
    fun `spec exposes all pane inputs`() {
        val navItems = listOf(BottomNavItem(label = "首页", resId = 1))
        val hotKeys = listOf(HotKey(id = "1", link = "https://a.com", name = "热词"))
        val listState = LazyListState()

        val spec = MainPaneSpec(
            navItems = navItems,
            navIndex = 0,
            hotKeyResult = hotKeys,
            homeListState = listState,
        )

        assertEquals(navItems, spec.navItems)
        assertEquals(0, spec.navIndex)
        assertEquals(hotKeys, spec.hotKeyResult)
        assertSame(listState, spec.homeListState)
    }
}

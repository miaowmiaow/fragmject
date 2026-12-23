package com.miaowmiaow.feature.calendar.nav

import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.core.navigation.runtime.NavContentRegistry
import com.miaowmiaow.feature.calendar.CalendarNavKey
import com.miaowmiaow.feature.calendar.ui.calendar.CalendarScreen

/**
 * Calendar Feature 导航内容贡献者：注册本域 NavKey → 渲染器映射。
 */
object CalendarNavContentContributor : NavContentContributor {
    override fun contribute(registry: NavContentRegistry) {
        registry.register<CalendarNavKey> {
            CalendarScreen()
        }
    }
}

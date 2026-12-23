package com.miaowmiaow.core.navigation.contract

/**
 * 日历域导航契约（语义动作，不含任何 NavKey）。
 *
 * 由 `:app` 组合根实现并映射到具体路由；调用方（我的页菜单等）依赖本接口而非目标 feature 的 NavKey。
 */
interface CalendarNavigator {

    /** 打开日历页。 */
    fun openCalendar()
}

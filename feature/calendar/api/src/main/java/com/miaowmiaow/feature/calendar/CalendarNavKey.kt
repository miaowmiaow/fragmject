package com.miaowmiaow.feature.calendar

import com.miaowmiaow.core.navigation.contract.DetailPaneNavKey
import com.miaowmiaow.core.navigation.contract.SingletonNavKey
import kotlinx.serialization.Serializable

/**
 * Calendar Feature — 日历域路由表。
 *
 * 日历经「我的」菜单独立进入；原位于演示页「日历控件」页签。
 */
@Serializable
object CalendarNavKey : DetailPaneNavKey, SingletonNavKey

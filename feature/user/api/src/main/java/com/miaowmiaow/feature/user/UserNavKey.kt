package com.miaowmiaow.feature.user

import com.miaowmiaow.core.navigation.contract.DetailPaneNavKey
import com.miaowmiaow.core.navigation.contract.RequiresAuth
import com.miaowmiaow.core.navigation.contract.SingletonNavKey
import kotlinx.serialization.Serializable

/**
 * User Feature — 用户域路由表。
 *
 * 用户主页、我的积分、积分排行榜、系统设置、浏览历史。
 */
@Serializable
data class UserNavKey(val userId: String) : DetailPaneNavKey

@Serializable
object SettingNavKey : DetailPaneNavKey, SingletonNavKey

/** 漂浮宠物配置页（入口在系统设置内）。 */
@Serializable
object PetSettingNavKey : DetailPaneNavKey, SingletonNavKey

/** WebView 相关配置页（入口在系统设置内）。 */
@Serializable
object WebSettingNavKey : DetailPaneNavKey, SingletonNavKey

@Serializable
object MyCoinNavKey : RequiresAuth, DetailPaneNavKey, SingletonNavKey

@Serializable
object BrowseHistoryNavKey : DetailPaneNavKey, SingletonNavKey

@Serializable
object RankNavKey : DetailPaneNavKey, SingletonNavKey
package com.miaowmiaow.feature.collection

import com.miaowmiaow.core.navigation.contract.DetailPaneNavKey
import com.miaowmiaow.core.navigation.contract.RequiresAuth
import com.miaowmiaow.core.navigation.contract.SingletonNavKey
import kotlinx.serialization.Serializable

/**
 * Collection Feature — 收藏/分享域路由表。
 *
 * 我的收藏、我的分享、新建分享。
 */
@Serializable
object MyCollectNavKey : RequiresAuth, DetailPaneNavKey, SingletonNavKey

@Serializable
object MyShareNavKey : RequiresAuth, DetailPaneNavKey, SingletonNavKey

/** 新建分享：需要登录，但走全屏页（**故意不**实现 DetailPaneNavKey）。 */
@Serializable
object ShareArticleNavKey : RequiresAuth, SingletonNavKey
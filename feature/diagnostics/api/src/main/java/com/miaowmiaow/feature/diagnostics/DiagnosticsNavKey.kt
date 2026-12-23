package com.miaowmiaow.feature.diagnostics

import com.miaowmiaow.core.navigation.contract.DetailPaneNavKey
import com.miaowmiaow.core.navigation.contract.SingletonNavKey
import kotlinx.serialization.Serializable

/** 本地崩溃诊断页（入口在系统设置内；仅本地保存/分享，不上传）。 */
@Serializable
object DiagnosticsNavKey : DetailPaneNavKey, SingletonNavKey

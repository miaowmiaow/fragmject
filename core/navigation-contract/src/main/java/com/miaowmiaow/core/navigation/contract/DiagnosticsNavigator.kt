package com.miaowmiaow.core.navigation.contract

/**
 * 诊断域导航契约（语义动作，不含任何 NavKey）。
 *
 * 由 `:app` 组合根实现并映射到具体路由；调用方（设置页等）依赖本接口而非目标 feature 的 NavKey。
 */
interface DiagnosticsNavigator {

    /** 打开本地崩溃诊断页。 */
    fun openDiagnostics()
}

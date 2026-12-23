package com.miaowmiaow.feature.diagnostics.nav

import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.core.navigation.runtime.NavContentRegistry
import com.miaowmiaow.feature.diagnostics.DiagnosticsNavKey
import com.miaowmiaow.feature.diagnostics.ui.DiagnosticsScreen

/**
 * Diagnostics Feature 导航内容贡献者：注册本域 NavKey → 渲染器映射。
 */
object DiagnosticsNavContentContributor : NavContentContributor {
    override fun contribute(registry: NavContentRegistry) {
        registry.register<DiagnosticsNavKey> {
            DiagnosticsScreen()
        }
    }
}

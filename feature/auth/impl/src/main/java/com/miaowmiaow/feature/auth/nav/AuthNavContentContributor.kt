package com.miaowmiaow.feature.auth.nav

import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.core.navigation.runtime.NavContentRegistry
import com.miaowmiaow.feature.auth.LoginNavKey
import com.miaowmiaow.feature.auth.RegisterNavKey
import com.miaowmiaow.feature.auth.ui.login.LoginScreen
import com.miaowmiaow.feature.auth.ui.register.RegisterScreen

/**
 * Auth Feature 导航内容贡献者：注册本域 NavKey → 渲染器映射。
 */
object AuthNavContentContributor : NavContentContributor {
    override fun contribute(registry: NavContentRegistry) {
        registry.register<LoginNavKey> {
            LoginScreen()
        }
        registry.register<RegisterNavKey> {
            RegisterScreen()
        }
    }
}

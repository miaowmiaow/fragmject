package com.miaowmiaow.feature.otp.nav

import com.miaowmiaow.core.navigation.runtime.LocalIsCurrentRoute
import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.core.navigation.runtime.NavContentRegistry
import androidx.compose.runtime.key
import com.miaowmiaow.feature.otp.AuthenticatorAddNavKey
import com.miaowmiaow.feature.otp.AuthenticatorExportQrNavKey
import com.miaowmiaow.feature.otp.AuthenticatorNavKey
import com.miaowmiaow.feature.otp.AuthenticatorTransferNavKey
import com.miaowmiaow.feature.otp.lock.AuthenticatorLockGate
import com.miaowmiaow.feature.otp.ui.add.AuthenticatorAddScreen
import com.miaowmiaow.feature.otp.ui.export.AuthenticatorExportQrScreen
import com.miaowmiaow.feature.otp.ui.list.AuthenticatorScreen
import com.miaowmiaow.feature.otp.ui.transfer.AuthenticatorTransferScreen

/**
 * Authenticator 的路由渲染注册。
 *
 * 由 Hilt 以 `Set<NavContentContributor>` 聚合（见 `AuthenticatorNavModule`），
 * app 组合根无需感知本模块即可渲染这些路由。
 *
 * **只有导出流程（转移 / 导出二维码）包 [AuthenticatorLockGate]**：列表与添加不锁，
 * 日常查看/复制验证码不做二次验证；导出会暴露 seed，必须认证。详情弹窗因此不再展示
 * seed（否则会绕过导出锁）。
 */
object AuthenticatorNavContentContributor : NavContentContributor {

    override fun contribute(registry: NavContentRegistry) {
        registry.register<AuthenticatorNavKey> { AuthenticatorScreen() }
        registry.register<AuthenticatorAddNavKey> { AuthenticatorAddScreen() }
        registry.register<AuthenticatorTransferNavKey> {
            AuthenticatorLockGate { _ -> AuthenticatorTransferScreen() }
        }
        registry.register<AuthenticatorExportQrNavKey> { navKey ->
            // 宽屏退场时仍可能调用旧详情内容；实际选择清除后不再挂载导出页。
            val isCurrent = LocalIsCurrentRoute.current
            if (isCurrent()) {
                key(navKey.ids, navKey.batch) {
                    AuthenticatorLockGate { canRender ->
                        AuthenticatorExportQrScreen(
                            ids = navKey.ids,
                            batch = navKey.batch,
                            canRender = { isCurrent() && canRender() },
                        )
                    }
                }
            }
        }
    }
}

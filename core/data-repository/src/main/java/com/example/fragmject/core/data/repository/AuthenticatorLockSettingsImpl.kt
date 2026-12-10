package com.example.fragmject.core.data.repository

import com.example.fragmject.core.data.contract.local.KeyValueLocalDataSource
import com.example.fragmject.core.domain.authenticator.AuthenticatorLockSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [AuthenticatorLockSettings] 的 KV 实现。
 *
 * 缺键回退由这里兜住：KV 首次读取返回空串，`toBooleanStrictOrNull()` 为 `null`，
 * 直接 `toBoolean()` 虽然也得到 false，但会把「脏值」和「未设置」混为一谈；
 * 这里显式回退 `false`（产品默认关闭），脏值同样按关闭处理，不会误开锁。
 */
@Singleton
class AuthenticatorLockSettingsImpl @Inject constructor(
    private val local: KeyValueLocalDataSource,
) : AuthenticatorLockSettings {

    override fun observeEnabled(): Flow<Boolean> =
        local.observeValue(KEY_ENABLED).map { value ->
            value.toBooleanStrictOrNull() ?: false
        }

    override suspend fun setEnabled(enabled: Boolean) {
        local.setValue(KEY_ENABLED, enabled.toString())
    }

    private companion object {
        const val KEY_ENABLED = "authenticator_lock_enabled"
    }
}

package com.example.fragmject.core.data.repository

import com.example.fragmject.core.data.contract.local.KeyValueLocalDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AuthenticatorLockSettingsImpl] 的缺键与写入语义。
 *
 * 重点是「未设置」必须回退关闭：锁默认开启会让存量用户升级后突然被挡在门外，
 * 而脏值若被 `toBoolean()` 当成 true，会得到一个用户从未开启过的锁。
 */
class AuthenticatorLockSettingsImplTest {

    @Test
    fun `KV 缺键时默认关闭`() = runTest {
        val repository = AuthenticatorLockSettingsImpl(FakeLocalDataSource())
        assertFalse(repository.observeEnabled().first())
    }

    @Test
    fun `写入 true 后读到开启`() = runTest {
        val local = FakeLocalDataSource()
        val repository = AuthenticatorLockSettingsImpl(local)

        repository.setEnabled(true)

        assertTrue(repository.observeEnabled().first())
        assertTrue(local.current[KEY] == "true")
    }

    @Test
    fun `写入 false 后读到关闭`() = runTest {
        val local = FakeLocalDataSource(mapOf(KEY to "true"))
        val repository = AuthenticatorLockSettingsImpl(local)

        repository.setEnabled(false)

        assertFalse(repository.observeEnabled().first())
    }

    @Test
    fun `脏值按关闭处理`() = runTest {
        val repository = AuthenticatorLockSettingsImpl(FakeLocalDataSource(mapOf(KEY to "yes")))
        assertFalse(repository.observeEnabled().first())
    }

    /** 内存版本地端口：按 key 存字符串，模拟 KV 的「缺键返回空串」语义。 */
    private class FakeLocalDataSource(
        initial: Map<String, String> = emptyMap(),
    ) : KeyValueLocalDataSource {
        private val values = MutableStateFlow(initial.toMap())

        val current: Map<String, String>
            get() = values.value

        override fun observeValue(key: String): Flow<String> = values.map { it[key] ?: "" }

        override suspend fun setValue(key: String, value: String): Boolean {
            values.value = values.value + (key to value)
            return true
        }
    }

    private companion object {
        const val KEY = "authenticator_lock_enabled"
    }
}

package com.miaowmiaow.core.data.repository.diagnostics

import com.miaowmiaow.core.diagnostics.crash.CrashAppInfo
import com.miaowmiaow.core.diagnostics.crash.CrashBootstrap
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsCrashKind
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsCrashSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 端到端覆盖仓储到崩溃引擎的本地路径：安装引擎 → 处理器写盘 → 刷新/读取 → 关闭即删除 → 重开/清除。
 * 只安装一次引擎（进程单例），因此集中在单个用例中验证，避免依赖跨用例的静态状态。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiagnosticsRepositoryImplTest {

    @Test
    fun `repository exposes local logs toggles capture and reads export detail`() = runTest {
        val app = RuntimeEnvironment.getApplication()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        try {
            val engine = CrashBootstrap.install(
                app,
                CrashAppInfo("1.6.0", 160L, "debug", "repo-test-build"),
            )
            assertNotNull(engine)
            val handler = Thread.getDefaultUncaughtExceptionHandler()
            assertNotNull(handler)
            handler!!.uncaughtException(
                Thread.currentThread(),
                IllegalStateException("password=repo-secret failed"),
            )

            val repository = DiagnosticsRepositoryImpl()
            repository.refresh()
            val initial = repository.state.value
            assertTrue(initial.captureEnabled)
            assertEquals(1, initial.logs.size)
            val log = initial.logs.single()
            assertEquals(DiagnosticsCrashSource.JAVA, log.source)
            assertEquals(DiagnosticsCrashKind.JAVA, log.kind)
            assertNotNull(log.exceptionClass)
            assertTrue(log.sizeBytes > 0L)
            assertEquals(log.sizeBytes, initial.totalBytes)

            val detail = repository.readDetail(log.id)
            assertNotNull(detail)
            assertTrue(detail!!.previewText.contains("<redacted>"))
            assertFalse(detail.previewText.contains("repo-secret"))
            assertTrue(detail.jsonText.contains("\"buildId\":\"repo-test-build\""))

            val disabled = repository.setCaptureEnabled(false)
            assertTrue(disabled.success)
            assertFalse(repository.state.value.captureEnabled)
            assertTrue(repository.state.value.logs.isEmpty())
            assertNull(repository.readDetail(log.id))

            val enabled = repository.setCaptureEnabled(true)
            assertTrue(enabled.success)
            assertTrue(repository.state.value.captureEnabled)
            assertNull(repository.readDetail("missing.json"))

            val cleared = repository.clearAll()
            assertTrue(cleared.success)
            assertTrue(repository.state.value.logs.isEmpty())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        }
    }
}

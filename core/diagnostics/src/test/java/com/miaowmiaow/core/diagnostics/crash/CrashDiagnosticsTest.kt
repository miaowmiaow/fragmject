package com.miaowmiaow.core.diagnostics.crash

import android.app.Application
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrashDiagnosticsTest {

    private val appInfo = CrashAppInfo("1.6.0", 160L, "debug", "test-build")
    private var originalHandler: Thread.UncaughtExceptionHandler? = null

    @Before
    fun setUp() {
        originalHandler = Thread.getDefaultUncaughtExceptionHandler()
        CrashBootstrap.resetForTests()
    }

    @After
    fun tearDown() {
        CrashBootstrap.resetForTests()
        Thread.setDefaultUncaughtExceptionHandler(originalHandler)
    }

    @Test
    fun `install is idempotent and reset restores previous handler`() {
        val app = RuntimeEnvironment.getApplication()
        val fallback = Thread.UncaughtExceptionHandler { _, _ -> }
        Thread.setDefaultUncaughtExceptionHandler(fallback)

        val first = CrashBootstrap.install(app, appInfo)
        val second = CrashBootstrap.install(app, appInfo)

        assertNotNull(first)
        assertSame(first, second)
        assertSame(first, CrashBootstrap.installedOrNull())
        assertTrue(Thread.getDefaultUncaughtExceptionHandler() is CrashUncaughtExceptionHandler)

        CrashBootstrap.resetForTests()

        assertSame(fallback, Thread.getDefaultUncaughtExceptionHandler())
    }

    @Test
    fun `record java crash persists redacted envelope with build id and readable detail`() {
        val engine = install(RuntimeEnvironment.getApplication())!!
        val throwable = IllegalStateException("GET https://example.com/a?token=secret failed password=hunter2")

        engine.recordJavaCrash(Thread.currentThread(), throwable)

        val logs = engine.listLogs()
        assertEquals(1, logs.size)
        val summary = logs.single()
        assertEquals(CrashSource.JAVA, summary.source)
        assertEquals(CrashKind.JAVA, summary.kind)
        assertEquals(IllegalStateException::class.java.name, summary.exceptionClass)
        assertTrue(summary.sizeBytes > 0L)

        val detail = engine.readLog(summary.fileName)
        assertNotNull(detail)
        assertFalse(detail!!.previewText.contains("secret"))
        assertFalse(detail.previewText.contains("hunter2"))
        assertTrue(detail.previewText.contains("<redacted>"))
        assertTrue(detail.previewText.contains("构建标识: test-build"))
        assertTrue(detail.jsonText.contains("\"buildId\":\"test-build\""))
        val decoded = CrashJsonCodec().decode(detail.jsonText)
        assertEquals(appInfo, decoded.app)
        assertTrue(decoded.exception?.stack.orEmpty().contains("CrashDiagnosticsTest"))
    }

    @Test
    fun `disable deletes logs and blocks further capture until re-enabled`() {
        val engine = install(RuntimeEnvironment.getApplication())!!
        engine.recordJavaCrash(Thread.currentThread(), RuntimeException("first"))
        assertEquals(1, engine.listLogs().size)

        assertTrue(engine.setCaptureEnabled(false))
        assertFalse(engine.isCaptureEnabled())
        assertTrue(engine.listLogs().isEmpty())

        engine.recordJavaCrash(Thread.currentThread(), RuntimeException("while disabled"))
        assertTrue(engine.listLogs().isEmpty())

        assertTrue(engine.setCaptureEnabled(true))
        engine.recordJavaCrash(Thread.currentThread(), RuntimeException("second"))
        assertEquals(1, engine.listLogs().size)
        assertTrue(engine.readLog(engine.listLogs().single().fileName)!!.previewText.contains("second"))
    }

    @Test
    fun `clear all removes logs so stale exit info cannot reappear`() {
        val engine = install(RuntimeEnvironment.getApplication())!!
        engine.recordJavaCrash(Thread.currentThread(), RuntimeException("first"))

        assertTrue(engine.clearAll())

        assertTrue(engine.listLogs().isEmpty())
        assertTrue(engine.isCaptureEnabled())
        assertTrue(engine.readLog("crash-missing.json") == null)
    }

    @Test
    fun `installed handler records crash then delegates and maintenance does not throw`() {
        var delegated = 0
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> delegated++ }
        val engine = install(RuntimeEnvironment.getApplication())!!
        val current = Thread.getDefaultUncaughtExceptionHandler()
        assertTrue(current is CrashUncaughtExceptionHandler)

        current!!.uncaughtException(Thread.currentThread(), IllegalStateException("via handler"))

        assertEquals(1, delegated)
        assertEquals(1, engine.listLogs().size)
        engine.runDeferredMaintenance()
        assertEquals(1, engine.listLogs().size)
    }

    private fun install(app: Application): CrashDiagnostics? = CrashBootstrap.install(app, appInfo)
}

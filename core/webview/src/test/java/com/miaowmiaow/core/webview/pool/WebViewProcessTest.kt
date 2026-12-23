package com.miaowmiaow.core.webview.pool

import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewProcessTest {

    @Test
    fun `main process matches package name`() {
        assertTrue(isMainProcessName("com.miaowmiaow.app", "com.miaowmiaow.app"))
    }

    @Test
    fun `secondary process does not match package name`() {
        assertFalse(isMainProcessName("com.miaowmiaow.app:remote", "com.miaowmiaow.app"))
    }

    @Test
    fun `unknown process name falls back to main`() {
        assertTrue(isMainProcessName(null, "com.miaowmiaow.app"))
    }

    @Test
    fun `linkage error from webview init is captured`() {
        val error = ExceptionInInitializerError(RuntimeException("provider broken"))

        val result = runCatchingWebViewInit<Unit> { throw error }

        assertTrue(result.isFailure)
        assertSame(error, result.exceptionOrNull())
    }

    @Test
    fun `runtime exception from webview init is captured`() {
        val result = runCatchingWebViewInit<Unit> {
            throw IllegalStateException("Using WebView from more than one process")
        }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    @Test(expected = OutOfMemoryError::class)
    fun `out of memory is not swallowed`() {
        runCatchingWebViewInit<Unit> { throw OutOfMemoryError("no memory") }
    }
}

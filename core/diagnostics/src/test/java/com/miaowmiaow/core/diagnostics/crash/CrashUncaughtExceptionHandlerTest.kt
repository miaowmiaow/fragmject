package com.miaowmiaow.core.diagnostics.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashUncaughtExceptionHandlerTest {

    @Test
    fun `records crash before delegating to previous handler`() {
        val order = mutableListOf<String>()
        val throwable = IllegalStateException("boom")
        val handler = CrashUncaughtExceptionHandler(
            onCrash = { _, error ->
                assertEquals(throwable, error)
                order += "record"
            },
            previous = Thread.UncaughtExceptionHandler { _, error ->
                assertEquals(throwable, error)
                order += "previous"
            },
        )

        handler.uncaughtException(Thread.currentThread(), throwable)

        assertEquals(listOf("record", "previous"), order)
    }

    @Test
    fun `recording failure never blocks previous handler`() {
        var previousCalled = false
        val handler = CrashUncaughtExceptionHandler(
            onCrash = { _, _ -> throw IllegalStateException("recorder failed") },
            previous = Thread.UncaughtExceptionHandler { _, _ -> previousCalled = true },
        )

        handler.uncaughtException(Thread.currentThread(), RuntimeException("original"))

        assertTrue(previousCalled)
    }

    @Test
    fun `rethrows original crash when previous handler is null`() {
        val original = RuntimeException("original")
        val handler = CrashUncaughtExceptionHandler(onCrash = { _, _ -> }, previous = null)

        val thrown = try {
            handler.uncaughtException(Thread.currentThread(), original)
            null
        } catch (error: Throwable) {
            error
        }

        assertEquals(original, thrown)
    }

    @Test
    fun `reentrant invocation records only once and still delegates`() {
        var records = 0
        var delegates = 0
        lateinit var handler: CrashUncaughtExceptionHandler
        handler = CrashUncaughtExceptionHandler(
            onCrash = { _, _ ->
                records++
                if (records == 1) {
                    handler.uncaughtException(Thread.currentThread(), RuntimeException("nested"))
                }
            },
            previous = Thread.UncaughtExceptionHandler { _, _ -> delegates++ },
        )
        val outer = RuntimeException("outer")

        handler.uncaughtException(Thread.currentThread(), outer)

        assertEquals(1, records)
        assertTrue(delegates >= 1)
    }
}

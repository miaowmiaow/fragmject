package com.miaowmiaow.core.diagnostics.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashQuotaPolicyTest {

    private val now = 1_000_000_000L

    @Test
    fun `keeps newest entries within count and removes overflow`() {
        val entries = (1..35).map { index ->
            CrashQuotaPolicy.Entry("crash-$index.json", now - index * 1_000L, 10L)
        }

        val remove = CrashQuotaPolicy.selectForRemoval(entries, now)

        assertEquals(5, remove.size)
        assertEquals((31..35).map { "crash-$it.json" }.toSet(), remove)
    }

    @Test
    fun `removes entries older than max age`() {
        val fresh = CrashQuotaPolicy.Entry("fresh.json", now - 1_000L, 10L)
        val boundary = CrashQuotaPolicy.Entry("boundary.json", now - CrashStorageKeys.MAX_AGE_MILLIS, 10L)
        val stale = CrashQuotaPolicy.Entry("stale.json", now - CrashStorageKeys.MAX_AGE_MILLIS - 1L, 10L)

        val remove = CrashQuotaPolicy.selectForRemoval(listOf(fresh, boundary, stale), now)

        assertEquals(setOf("stale.json"), remove)
    }

    @Test
    fun `removes oldest entries beyond total byte budget but keeps newest`() {
        val entries = listOf(
            CrashQuotaPolicy.Entry("newest.json", now - 1_000L, 600L),
            CrashQuotaPolicy.Entry("middle.json", now - 2_000L, 600L),
            CrashQuotaPolicy.Entry("oldest.json", now - 3_000L, 600L),
        )

        val remove = CrashQuotaPolicy.selectForRemoval(entries, now, maxTotalBytes = 1_500L)

        assertEquals(setOf("oldest.json"), remove)
    }

    @Test
    fun `future timestamps are kept when other limits allow`() {
        val future = CrashQuotaPolicy.Entry("future.json", now + 60_000L, 10L)

        val remove = CrashQuotaPolicy.selectForRemoval(listOf(future), now)

        assertTrue(remove.isEmpty())
    }

    @Test
    fun `empty entries produces empty removal set`() {
        assertTrue(CrashQuotaPolicy.selectForRemoval(emptyList(), now).isEmpty())
    }

    @Test
    fun `tie breaker by file name is deterministic`() {
        val a = CrashQuotaPolicy.Entry("crash-a.json", now, 10L)
        val b = CrashQuotaPolicy.Entry("crash-b.json", now, 10L)

        val remove = CrashQuotaPolicy.selectForRemoval(listOf(a, b), now, maxFiles = 1)

        assertEquals(setOf("crash-a.json"), remove)
        assertNull(remove.firstOrNull { it == "crash-b.json" })
    }
}

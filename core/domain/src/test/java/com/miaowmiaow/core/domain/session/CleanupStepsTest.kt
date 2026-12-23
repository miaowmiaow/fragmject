package com.miaowmiaow.core.domain.session

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

/**
 * 统一清理步骤执行器：全部执行、失败聚合、取消最后抛出。
 */
class CleanupStepsTest {

    @Test
    fun `all steps run in order and return null when nothing fails`() = runBlocking {
        val ran = mutableListOf<Int>()
        val failure = runAllCleanupSteps(
            listOf(
                { ran += 1 },
                { ran += 2 },
            ),
        )
        assertNull(failure)
        assertEquals(listOf(1, 2), ran)
    }

    @Test
    fun `later steps still run and non cancellation failures are aggregated`() = runBlocking {
        val first = IllegalStateException("first")
        val second = IllegalArgumentException("second")
        val ran = mutableListOf<Int>()
        val failure = runAllCleanupSteps(
            listOf(
                { ran += 1; throw first },
                { ran += 2 },
                { ran += 3; throw second },
            ),
        )
        assertSame(first, failure)
        assertEquals(listOf(1, 2, 3), ran)
        assertEquals(1, failure!!.suppressed.size)
        assertSame(second, failure.suppressed[0])
    }

    @Test
    fun `cancellation is recorded and rethrown after all steps`() = runBlocking {
        val cancel1 = CancellationException("c1")
        val cancel2 = CancellationException("c2")
        val failure = IllegalStateException("boom")
        val ran = mutableListOf<Int>()
        try {
            runAllCleanupSteps(
                listOf(
                    { ran += 1; throw cancel1 },
                    { ran += 2; throw failure },
                    { ran += 3; throw cancel2 },
                ),
            )
            fail("expected cancellation to be rethrown")
        } catch (e: CancellationException) {
            assertSame(cancel1, e)
            assertEquals(listOf(1, 2, 3), ran)
            assertEquals(2, e.suppressed.size)
            assertSame(cancel2, e.suppressed[0])
            assertSame(failure, e.suppressed[1])
        }
    }

    @Test
    fun `single cancellation is rethrown unchanged`() = runBlocking {
        val cancel = CancellationException("only")
        val error = runCatching {
            runAllCleanupSteps(listOf({ throw cancel }))
        }.exceptionOrNull()
        assertSame(cancel, error)
        assertEquals(0, cancel.suppressed.size)
    }
}

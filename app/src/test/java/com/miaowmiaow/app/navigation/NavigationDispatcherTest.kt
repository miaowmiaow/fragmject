package com.miaowmiaow.app.navigation

import androidx.navigation3.runtime.NavKey
import com.miaowmiaow.core.navigation.contract.AuthEntryToken
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationDispatcherTest {
    private data class TestKey(val id: Int) : NavKey

    /** 纯 JUnit 下 Looper 不可用：构造后替换主线程断言。 */
    private fun newDispatcher(): NavigationDispatcher =
        NavigationDispatcher().apply { assertMainThread = {} }

    @Test
    fun `non main thread assertion failure is propagated`() {
        val dispatcher = NavigationDispatcher().apply {
            assertMainThread = { throw IllegalStateException("not main thread") }
        }
        val error = runCatching { dispatcher.navigate(TestKey(1)) }.exceptionOrNull()
        assertEquals("not main thread", error?.message)
    }

    @Test
    fun `commands before binding are replayed in order`() {
        val dispatcher = newDispatcher()
        val events = mutableListOf<String>()
        dispatcher.navigate(TestKey(1))
        dispatcher.navigateUp()
        dispatcher.popBackStack(TestKey(2))
        val attempt = AuthEntryToken().beginAttempt()
        dispatcher.onAuthSuccess(attempt, 7L)

        dispatcher.bind(
            navigate = { events += "navigate:${(it as TestKey).id}" },
            navigateUp = { events += "up" },
            popBackStack = { events += "pop:${(it as TestKey).id}" },
            onAuthSuccess = { replayed, id ->
                org.junit.Assert.assertSame(attempt, replayed)
                events += "auth:$id"
            },
        )

        assertEquals(listOf("navigate:1", "up", "pop:2", "auth:7"), events)
    }

    @Test
    fun `released graph does not receive new commands`() {
        val dispatcher = newDispatcher()
        val oldEvents = mutableListOf<NavKey>()
        val newEvents = mutableListOf<NavKey>()
        val release = dispatcher.bind({ oldEvents += it }, {}, {}, { _, _ -> })
        release()
        dispatcher.navigate(TestKey(1))
        dispatcher.bind({ newEvents += it }, {}, {}, { _, _ -> })

        assertEquals(emptyList<NavKey>(), oldEvents)
        assertEquals(listOf(TestKey(1)), newEvents)
    }

    @Test
    fun `old owner cannot release a newer graph`() {
        val dispatcher = newDispatcher()
        val events = mutableListOf<NavKey>()
        val releaseOld = dispatcher.bind({}, {}, {}, { _, _ -> })
        dispatcher.bind({ events += it }, {}, {}, { _, _ -> })
        releaseOld()
        dispatcher.navigate(TestKey(2))

        assertEquals(listOf(TestKey(2)), events)
    }

    @Test
    fun `reentrant commands during replay are appended to the queue`() {
        val dispatcher = newDispatcher()
        val events = mutableListOf<NavKey>()
        dispatcher.navigate(TestKey(1))
        dispatcher.navigate(TestKey(2))
        dispatcher.bind(
            navigate = {
                events += it
                if (it == TestKey(1)) dispatcher.navigate(TestKey(3))
            },
            navigateUp = {},
            popBackStack = {},
            onAuthSuccess = { _, _ -> },
        )

        assertEquals(listOf(TestKey(1), TestKey(2), TestKey(3)), events)
    }
}

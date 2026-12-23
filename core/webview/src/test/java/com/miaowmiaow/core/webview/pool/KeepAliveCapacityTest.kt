package com.miaowmiaow.core.webview.pool

import org.junit.Assert.assertEquals
import org.junit.Test

/** WebView keep-alive 池容量分档的边界：低端 1 / 中端 2 / 高端 4（原 2/4/8 对半下调）。 */
class KeepAliveCapacityTest {

    @Test
    fun `capacity is capped at four for high end devices`() {
        assertEquals(4, keepAliveCapacityFor(512))
        assertEquals(4, keepAliveCapacityFor(1024))
    }

    @Test
    fun `capacity is two for mid range devices`() {
        assertEquals(2, keepAliveCapacityFor(256))
        assertEquals(2, keepAliveCapacityFor(511))
    }

    @Test
    fun `capacity is one for low end devices`() {
        assertEquals(1, keepAliveCapacityFor(255))
        assertEquals(1, keepAliveCapacityFor(128))
        assertEquals(1, keepAliveCapacityFor(0))
    }
}

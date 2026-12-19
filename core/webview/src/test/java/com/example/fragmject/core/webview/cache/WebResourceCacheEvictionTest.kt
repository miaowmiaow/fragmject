package com.example.fragmject.core.webview.cache

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 缓存淘汰必须同时满足文件数与总字节数上限，且优先删最旧文件。 */
class WebResourceCacheEvictionTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `evicts oldest until file count fits`() {
        val oldest = file("a", size = 10, mtime = 1_000)
        val middle = file("b", size = 20, mtime = 2_000)
        val newest = file("c", size = 30, mtime = 3_000)

        val victims = evictionCandidates(listOf(oldest, middle, newest), maxFiles = 2, maxBytes = 1_000)

        assertEquals(listOf(oldest), victims)
    }

    @Test
    fun `evicts oldest until byte budget fits`() {
        val oldest = file("a", size = 10, mtime = 1_000)
        val middle = file("b", size = 20, mtime = 2_000)
        val newest = file("c", size = 30, mtime = 3_000)

        // 总 60 字节，预算 35：删 a(10) 后 50 仍超，再删 b(20) 后 30 达标
        val victims = evictionCandidates(listOf(oldest, middle, newest), maxFiles = 10, maxBytes = 35)

        assertEquals(listOf(oldest, middle), victims)
        assertTrue("最新的文件必须保留", newest !in victims)
    }

    @Test
    fun `keeps every file when both limits fit`() {
        val files = listOf(
            file("a", size = 10, mtime = 1_000),
            file("b", size = 20, mtime = 2_000),
        )

        assertTrue(evictionCandidates(files, maxFiles = 2, maxBytes = 30).isEmpty())
    }

    private fun file(name: String, size: Int, mtime: Long): File =
        temporaryFolder.newFile(name).apply {
            writeBytes(ByteArray(size))
            setLastModified(mtime)
        }
}

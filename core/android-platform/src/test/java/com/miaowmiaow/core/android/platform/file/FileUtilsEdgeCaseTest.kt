package com.miaowmiaow.core.android.platform.file

import android.net.Uri
import com.miaowmiaow.core.android.platform.cache.CacheUtils
import com.miaowmiaow.core.android.platform.digest.DigestUtils
import com.miaowmiaow.core.android.platform.media.contentResolverQueryPath
import com.miaowmiaow.core.android.platform.media.getBitmapPathFromUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
class FileUtilsEdgeCaseTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `digest md5 matches known values`() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", DigestUtils.md5Hex(""))
        assertEquals("5d41402abc4b2a76b9719d911017c592", DigestUtils.md5Hex("hello"))
    }

    @Test
    fun `file utils format size and compute size and delete`() {
        assertEquals("0KB", FileUtils.formatSize(500.0))
        assertEquals("1.50KB", FileUtils.formatSize(1_500.0))
        assertEquals("1.50MB", FileUtils.formatSize(1_500_000.0))
        assertEquals("1.50GB", FileUtils.formatSize(1_500_000_000.0))
        assertEquals("1.50TB", FileUtils.formatSize(1_500_000_000_000.0))

        val dir = temporaryFolder.newFolder("sizes")
        File(dir, "a.bin").writeBytes(ByteArray(10))
        File(dir, "nested").mkdirs()
        File(dir, "nested/b.bin").writeBytes(ByteArray(20))
        assertEquals(30L, FileUtils.getSize(dir))
        assertEquals(0L, FileUtils.getSize(File(dir, "missing")))
        FileUtils.delete(File(dir, "a.bin"))
        assertFalse(File(dir, "a.bin").exists())
        FileUtils.delete(dir)
        assertFalse("目录自身也应被删除", dir.exists())
        assertFalse(File(dir, "nested/b.bin").exists())
        FileUtils.delete(null)
        assertNotNull(FileUtils.isSDCardAlive())
    }

    @Test
    fun `file io reads streams and handles null and errors`() {
        assertNull(readStreamBytesInternal(null, 5))
        assertEquals("ab", String(readStreamBytesInternal(ByteArrayInputStream("ab".toByteArray()), 5)!!))
        assertNull(
            readStreamBytesInternal(
                object : InputStream() {
                    override fun read(): Int = throw IOException("failed")
                    override fun read(b: ByteArray, off: Int, len: Int): Int = throw IOException("failed")
                },
                2,
            ),
        )
        val context = RuntimeEnvironment.getApplication()
        assertEquals("", readAssetStringInternal(context, "missing_asset.txt"))
        quickCloseInternal(null)
        quickCloseInternal(ByteArrayInputStream(ByteArray(0)))
        quickCloseInternal { throw IOException("close failed") }
    }

    @Test
    fun `mime helpers cover magic codes and missing files`() {
        assertEquals("image/jpeg", parseHeadCodeInternal("ffd8ffe0"))
        assertEquals("image/png", parseHeadCodeInternal("89504E47"))
        assertEquals("application/pdf", parseHeadCodeInternal("255044462D312E"))
        assertEquals("application/zip", parseHeadCodeInternal("504B0304"))
        assertEquals("*/*", parseHeadCodeInternal("000000"))

        val png = File(temporaryFolder.root, "image")
        png.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0, 0, 0, 0))
        assertEquals("image/png", getFileTypeCodeInternal(png))
        assertEquals("image/png", FileUtils.getFileMimeType(png))
        assertEquals("*/*", FileUtils.getFileMimeType(File(temporaryFolder.root, "missing")))
        assertEquals("", readFileHeadStringInternal(File(temporaryFolder.root, "missing")))

        val pdf = File(temporaryFolder.root, "doc.pdf")
        pdf.writeBytes("%PDF-1.7".toByteArray())
        assertTrue(FileUtils.getFileMimeType(pdf).isNotEmpty())
        assertTrue(getFileTypeCodeInternal(pdf).isNotEmpty())
    }

    @Test
    fun `cache utils create directories and clear children except protected`() {
        val context = RuntimeEnvironment.getApplication()
        val dir = CacheUtils.getDirFile(context, "test_cache_a")
        assertTrue(dir.isDirectory)
        assertEquals(CacheUtils.getDirPath(context, "test_cache_a"), dir.absolutePath)
        val internalDir = CacheUtils.getInternalDirFile(context, "test_internal_cache")
        assertTrue(internalDir.isDirectory)
        assertEquals(
            CacheUtils.getInternalDirPath(context, "test_internal_cache"),
            internalDir.absolutePath
        )

        val keep = File(context.cacheDir, "keep_dir").apply { mkdirs() }
        val keepFile = File(keep, "keep.bin").apply { writeBytes(byteArrayOf(1)) }
        val junk = File(context.cacheDir, "junk.bin").apply { writeBytes(byteArrayOf(2)) }

        kotlinx.coroutines.runBlocking {
            assertTrue(CacheUtils.getTotalSize(context).endsWithAnyOf("KB", "MB", "GB", "TB"))
        }
        kotlinx.coroutines.runBlocking {
            CacheUtils.clearAllCache(context, protectedNames = setOf("keep_dir"))
        }
        assertTrue(keepFile.isFile)
        assertFalse(junk.exists())
    }

    @Test
    fun `uri path utils convert file and unsupported schemes`() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals("/tmp/a.jpg", context.getBitmapPathFromUri(Uri.parse("file:///tmp/a.jpg")))
        assertEquals("", context.getBitmapPathFromUri(Uri.parse("https://example.com/a.jpg")))
        assertEquals("", context.contentResolverQueryPath(Uri.parse("content://missing.provider/item")))
    }

    private fun String.endsWithAnyOf(vararg suffixes: String): Boolean =
        suffixes.any { endsWith(it) }
}

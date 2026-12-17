package com.example.fragmject.core.network

import com.example.fragmject.core.data.contract.model.ApiCode
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OkHttpFileDownloaderTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `download writes body and collects cache headers`() = runBlocking {
        val dir = temporaryFolder.newFolder("download")
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Cache-Control", "max-age=60")
                    .header("Vary", "Cookie")
                    .header("Content-Type", "text/plain")
                    .header("Content-Encoding", "gzip")
                    .body("hello".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()
        val downloader = OkHttpFileDownloader(client)

        val result = downloader.downloadWithHeaders(
            url = "https://example.com/a.txt",
            savePath = dir.path,
            fileName = "a.txt",
            headers = mapOf("X-Test" to "1"),
        )

        assertEquals(ApiCode.SUCCESS, result.response.errorCode)
        assertEquals("hello", File(dir, "a.txt").readText())
        assertEquals("max-age=60", result.headers["Cache-Control"])
        assertEquals("Cookie", result.headers["Vary"])
        assertEquals("text/plain", result.headers["Content-Type"])
        assertNull(result.headers["Content-Encoding"])

        val legacy = downloader.download("https://example.com/a.txt", dir.path, "b.txt", emptyMap())
        assertEquals(ApiCode.SUCCESS, legacy.errorCode)
        assertTrue(File(dir, "b.txt").isFile)
    }

    @Test
    fun `download maps http failure and exception to client failure`() = runBlocking {
        val dir = temporaryFolder.newFolder("download-fail")
        val notFound = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not Found")
                    .body("missing".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val failed = OkHttpFileDownloader(notFound)
            .download("https://example.com/missing", dir.path, "missing.bin", emptyMap())

        assertEquals(ApiCode.CLIENT_FAILURE, failed.errorCode)
        assertTrue(failed.errorMsg.contains("http 404 Not Found"))

        val throwing = OkHttpClient.Builder()
            .addInterceptor { throw IOException("network down") }
            .build()
        val error = OkHttpFileDownloader(throwing)
            .download("https://example.com/x", dir.path, "x.bin", emptyMap())

        assertEquals(ApiCode.CLIENT_FAILURE, error.errorCode)
        assertEquals("network down", error.errorMsg)
    }

    @Test
    fun `cache relevant headers merges duplicate cache and vary values`() {
        val headers = okhttp3.Headers.Builder()
            .add("Cache-Control", "no-store")
            .add("Cache-Control", "max-age=600")
            .add("Vary", "Cookie")
            .add("Vary", "Accept-Encoding")
            .add("Content-Type", "text/html")
            .add("Content-Encoding", "gzip")
            .build()

        val relevant = headers.cacheRelevantHeaders()

        assertEquals("no-store, max-age=600", relevant["Cache-Control"])
        assertEquals("Cookie, Accept-Encoding", relevant["Vary"])
        assertEquals("text/html", relevant["Content-Type"])
        assertFalse(relevant.containsKey("Content-Encoding"))
    }
}

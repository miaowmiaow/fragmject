package com.miaowmiaow.core.network.http

import com.miaowmiaow.core.domain.session.SessionExpiryNotifier
import com.google.gson.GsonBuilder
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class NetworkHttpEdgeCaseTest {

    @Test
    fun `null safe gson adapter fills missing non null strings and preserves nullable ones`() {
        val gson = GsonBuilder().registerTypeAdapterFactory(NullSafeStringTypeAdapterFactory).create()

        val parsed = gson.fromJson(
            """{"optional":null,"count":3}""",
            SampleModel::class.java,
        )

        assertEquals("", parsed.name)
        assertEquals("", parsed.typedWithDefault)
        assertNull(parsed.optional)
        assertEquals(3, parsed.count)
        assertEquals("", parsed.inherited)

        val roundTrip = gson.fromJson(gson.toJson(parsed), SampleModel::class.java)
        assertEquals("", roundTrip.name)
        assertNull(roundTrip.optional)

        val noStrings = gson.fromJson("""{"value":1}""", NoStringModel::class.java)
        assertEquals(1, noStrings.value)
        assertEquals("""{"value":1}""", gson.toJson(noStrings))
    }

    @Test
    fun `session expiry interceptor notifies on login required response`() = runBlocking {
        val notifier = SessionExpiryNotifier()
        val received = CompletableDeferred<Unit>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            notifier.expired.first()
            received.complete(Unit)
        }
        val client = clientWith(
            SessionExpiryInterceptor(notifier),
            jsonResponder("""{"errorCode":"-1001","errorMsg":"请登录"}"""),
        )

        client.newCall(Request.Builder().url("https://www.wanandroid.com/lg/coin/info").build())
            .execute()
            .close()
        withTimeout(2_000.milliseconds) { received.await() }
        job.cancel()
    }

    @Test
    fun `explicit logout preserves the business response without broadcasting expiry`() = runBlocking {
        val notifier = SessionExpiryNotifier()
        val json = """{"errorCode":"-1001"}"""
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            notifier.expired.first()
            throw AssertionError("Explicit logout already owns local cleanup")
        }
        val client = clientWith(SessionExpiryInterceptor(notifier), jsonResponder(json))

        client.newCall(Request.Builder().url("https://www.wanandroid.com/user/logout/json").build())
            .execute().use { assertEquals(json, it.body.string()) }
        // Let any queued collector run before cancellation.
        kotlinx.coroutines.yield()
        job.cancel()
    }

    @Test
    fun `session expiry interceptor ignores non private failed large and malformed responses`() = runBlocking {
        val notifier = SessionExpiryNotifier()
        val expiry = SessionExpiryInterceptor(notifier)
        val json = """{"errorCode":"-1001"}"""

        clientWith(expiry, jsonResponder(json))
            .newCall(Request.Builder().url("https://www.wanandroid.com/article/list/0").build())
            .execute()
            .close()
        clientWith(
            expiry,
            jsonResponder("""{"errorCode":"-1001"}""", code = 500),
        ).newCall(Request.Builder().url("https://www.wanandroid.com/lg/coin").build())
            .execute()
            .close()
        clientWith(
            expiry,
            jsonResponder("""{"errorCode":"-1001","pad":"${"x".repeat(1500)}"}"""),
        ).newCall(Request.Builder().url("https://www.wanandroid.com/lg/coin").build())
            .execute()
            .close()

        assertTrue(containsLoginRequired("""{"errorCode":"-1001"}"""))
        assertFalse(containsLoginRequired("""{"errorCode":"0"}"""))
        assertFalse(containsLoginRequired("not json"))
        assertFalse(containsLoginRequired(""))
    }

    @Test
    fun `private api cache interceptor adds no store cache control`() = runBlocking {
        var lastRequest: Request? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(PrivateApiCacheInterceptor())
            .addInterceptor { chain ->
                lastRequest = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        client.newCall(Request.Builder().url("https://www.wanandroid.com/lg/collect/1").build()).execute().close()
        assertNotNull(lastRequest?.header("Cache-Control"))
        assertTrue(lastRequest?.header("Cache-Control").orEmpty().contains("no-store"))
        assertTrue(isPrivateApiPath("/user/lg/articles"))
        assertTrue(isPrivateApiPath("/user/logout/json"))
        assertFalse(isPrivateApiPath("/article/list/0"))

        client.newCall(Request.Builder().url("https://www.wanandroid.com/article/list/0").build()).execute().close()
        assertNull(lastRequest?.header("Cache-Control"))
    }

    @Test
    fun `debug logger logs sanitized request response and failures`() = runBlocking {
        val logs = mutableListOf<String>()
        val loggerClient = OkHttpClient.Builder()
            .addInterceptor(DebugHttpLogger(sink = { logs += it }))
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "application/json")
                    .header("Set-Cookie", "session=secret")
                    .body("""{"ok":true}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val request = Request.Builder()
            .url("https://www.wanandroid.com/user/login?token=secret")
            .header("Authorization", "Bearer secret")
            .header("Cookie", "session=secret")
            .post("username=a&password=b".toRequestBody("text/plain".toMediaType()))
            .build()

        loggerClient.newCall(request).execute().close()

        assertTrue(logs.any { it.contains("--> (request body omitted)") })
        assertTrue(logs.any { it.contains("Authorization: <redacted>") })
        assertTrue(logs.any { it.contains("Cookie: <redacted>") })
        assertTrue(logs.any { it.contains("Set-Cookie: <redacted>") })
        assertTrue(logs.any { it.contains("/user/login (") })
        assertFalse(logs.any { it.contains("token=secret") })
        assertFalse(logs.any { it.contains("<-- body:") })

        val normalLogs = mutableListOf<String>()
        val normalClient = OkHttpClient.Builder()
            .addInterceptor(DebugHttpLogger(sink = { normalLogs += it }))
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"ok":true}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        normalClient.newCall(Request.Builder().url("https://www.wanandroid.com/article/list/0").build())
            .execute()
            .close()
        assertTrue(normalLogs.any { it.contains("<-- body: {\"ok\":true}") })

        val binaryLogs = mutableListOf<String>()
        val binaryClient = OkHttpClient.Builder()
            .addInterceptor(DebugHttpLogger(logResponseBody = true, sink = { binaryLogs += it }))
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(byteArrayOf(1, 2, 3).toResponseBody("image/png".toMediaType()))
                    .build()
            }
            .build()
        binaryClient.newCall(Request.Builder().url("https://www.wanandroid.com/a.png").build()).execute().close()
        assertFalse(binaryLogs.any { it.contains("<-- body:") })

        val noTypeLogs = mutableListOf<String>()
        val noTypeClient = OkHttpClient.Builder()
            .addInterceptor(DebugHttpLogger(sink = { noTypeLogs += it }))
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("raw".toResponseBody())
                    .build()
            }
            .build()
        noTypeClient.newCall(Request.Builder().url("https://www.wanandroid.com/raw").build()).execute().close()
        assertFalse(noTypeLogs.any { it.contains("<-- body:") })

        val failureLogs = mutableListOf<String>()
        val failing = OkHttpClient.Builder()
            .addInterceptor(DebugHttpLogger(sink = { failureLogs += it }))
            .addInterceptor { throw IOException("boom") }
            .build()
        try {
            failing.newCall(Request.Builder().url("https://www.wanandroid.com/fail").build()).execute()
            throw AssertionError("must throw")
        } catch (expected: IOException) {
            assertEquals("boom", expected.message)
        }
        assertTrue(failureLogs.any { it.contains("FAILED (IOException)") })
    }

    private fun clientWith(vararg interceptors: okhttp3.Interceptor): OkHttpClient =
        OkHttpClient.Builder().apply {
            interceptors.forEach { addInterceptor(it) }
            connectTimeout(1, TimeUnit.SECONDS)
        }.build()

    private fun jsonResponder(json: String, code: Int = 200) = okhttp3.Interceptor { chain ->
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            .body(json.toResponseBody("application/json".toMediaType()))
            .build()
    }

    private data class NoStringModel(val value: Int = 0)

    private open class SampleBase {
        @Suppress("unused")
        var inherited: String = "base"
    }

    private data class SampleModel(
        val name: String,
        val typedWithDefault: String,
        val optional: String?,
        val count: Int,
    ) : SampleBase()
}

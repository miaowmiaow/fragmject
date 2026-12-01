package com.example.fragmject.core.network.http

import com.example.fragmject.core.domain.session.CookieStore
import okhttp3.Cache
import okhttp3.CookieJar as OkHttpCookieJar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OkHttpClientsTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val cookieJar = CookieJar(object : CookieStore {
        override fun getCookie(url: String): String? = null
        override fun setCookie(url: String, value: String) = Unit
        override fun flush() = Unit
        override suspend fun clearSession() = Unit
    })

    @Test
    fun `no cache client does not create disk cache`() {
        var cacheCreations = 0
        val clients = OkHttpClients(
            cacheFactory = {
                cacheCreations++
                Cache(temporaryFolder.newFolder("http"), 1024)
            },
            cookieJar = cookieJar,
        )

        val client = clients.noCache()

        assertNull(client.cache)
        assertSame(client, clients.noCache())
        assertEquals(0, cacheCreations)
    }

    @Test
    fun `api client has total call timeout while download client does not`() {
        val clients = OkHttpClients(
            cacheFactory = { Cache(temporaryFolder.newFolder("http"), 1024) },
            cookieJar = cookieJar,
        )

        val http = clients.http()
        try {
            // API 调用需要总超时，避免重定向/重试叠加后长时间挂住
            assertEquals(30_000, http.callTimeoutMillis)
            // 下载/图片走 noCache：大文件不能被 30s 总超时误杀
            assertEquals(0, clients.noCache().callTimeoutMillis)
        } finally {
            http.cache?.close()
        }
    }

    @Test
    fun `cache fill client never attaches cookies`() {
        val clients = OkHttpClients(
            cacheFactory = { error("cache fill must not create disk cache") },
            cookieJar = cookieJar,
        )

        val client = clients.cacheFill()

        // 匿名缓存条目必须与身份无关：client 不能持有会话 CookieJar
        assertSame(OkHttpCookieJar.NO_COOKIES, client.cookieJar)
        assertNull(client.cache)
    }

    @Test
    fun `clients share resources and create only one cache`() {
        var cacheCreations = 0
        val clients = OkHttpClients(
            cacheFactory = {
                cacheCreations++
                Cache(temporaryFolder.newFolder("http"), 1024)
            },
            cookieJar = cookieJar,
        )

        val media = clients.noCache()
        val http = clients.http()
        try {
            assertSame(http, clients.http())
            assertSame(http.connectionPool, media.connectionPool)
            assertSame(http.dispatcher, media.dispatcher)
            assertSame(http.cookieJar, media.cookieJar)
            assertEquals(1, cacheCreations)
        } finally {
            http.cache?.close()
        }
    }
}

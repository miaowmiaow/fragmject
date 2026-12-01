package com.example.fragmject.core.domain.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionHostsTest {

    @Test
    fun `derives www host and root domain from base url`() {
        val hosts = SessionHosts.fromBaseUrl("https://www.wanandroid.com/")

        assertEquals(listOf("www.wanandroid.com", "wanandroid.com"), hosts.hosts)
        assertEquals(
            listOf("https://www.wanandroid.com/", "https://wanandroid.com/"),
            hosts.cookieUrls,
        )
    }

    @Test
    fun `keeps scheme and does not duplicate root for non-www host`() {
        val hosts = SessionHosts.fromBaseUrl("http://api.example.com/v1/")

        assertEquals(listOf("api.example.com"), hosts.hosts)
        assertEquals(listOf("http://api.example.com/"), hosts.cookieUrls)
    }

    @Test
    fun `invalid url yields empty config`() {
        val hosts = SessionHosts.fromBaseUrl("not a url")

        assertTrue(hosts.hosts.isEmpty())
        assertTrue(hosts.cookieUrls.isEmpty())
    }
}

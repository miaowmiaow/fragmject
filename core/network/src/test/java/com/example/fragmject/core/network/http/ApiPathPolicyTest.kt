package com.example.fragmject.core.network.http

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 私密接口判定与会话失效识别的纯函数基线。 */
class ApiPathPolicyTest {

    @Test
    fun `private paths cover authenticated endpoints`() {
        assertTrue(isPrivateApiPath("/lg/collect/list/0/json"))
        assertTrue(isPrivateApiPath("/lg/coin/userinfo/json"))
        assertTrue(isPrivateApiPath("/user/lg/private_articles/0/json"))
        assertTrue(isPrivateApiPath("/user/logout/json"))
    }

    @Test
    fun `public and credential endpoints are not private paths`() {
        assertFalse(isPrivateApiPath("/article/list/0/json"))
        assertFalse(isPrivateApiPath("/user/login"))
        assertFalse(isPrivateApiPath("/user/register"))
        assertFalse(isPrivateApiPath("/user/1/share_articles/0/json"))
    }

    @Test
    fun `login required is detected from numeric error code`() {
        assertTrue(containsLoginRequired("""{"errorCode":-1001,"errorMsg":"请先登录"}"""))
        assertTrue(containsLoginRequired("""{"errorCode":-1001}"""))
    }

    @Test
    fun `success and malformed bodies are not login required`() {
        assertFalse(containsLoginRequired("""{"errorCode":0,"data":[]}"""))
        assertFalse(containsLoginRequired("""{"errorCode":"-1","errorMsg":"失败"}"""))
        assertFalse(containsLoginRequired("not-json"))
        assertFalse(containsLoginRequired(""))
    }
}

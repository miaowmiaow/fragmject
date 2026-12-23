package com.miaowmiaow.core.diagnostics.redaction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashRedactorTest {

    private val redactor = CrashRedactor()

    @Test
    fun `redacts url query and fragment`() {
        val raw = "GET https://img.example.com/a.png?token=abc&x-signature=xyz#frag failed"
        val redacted = redactor.redact(raw).orEmpty()

        assertEquals("GET https://img.example.com/a.png failed", redacted)
        assertFalse(redacted.contains("token="))
        assertFalse(redacted.contains("x-signature"))
    }

    @Test
    fun `redacts key value json and bearer secrets`() {
        val raw = """
            Authorization: Bearer abc.DEF-123
            password=hunter2&user=alice
            {"token":"json-secret","password":"p@ss","name":"alice"}
            cookie=sessionid-123; x-signature=sig-1
        """.trimIndent()
        val redacted = redactor.redact(raw).orEmpty()

        assertFalse(redacted.contains("abc.DEF-123"))
        assertFalse(redacted.contains("hunter2"))
        assertFalse(redacted.contains("json-secret"))
        assertFalse(redacted.contains("p@ss"))
        assertFalse(redacted.contains("sessionid-123"))
        assertFalse(redacted.contains("sig-1"))
        assertTrue(redacted.contains("user=alice"))
        assertTrue(redacted.contains("<redacted>"))
    }

    @Test
    fun `redacts absolute paths emails and phone numbers but keeps stack frames`() {
        val raw = """
            open /data/user/0/com.miaowmiaow/files/a.txt failed for alice@example.com, call 13800138000
            at com.miaowmiaow.Foo.bar(Foo.kt:123)
        """.trimIndent()
        val redacted = redactor.redact(raw).orEmpty()

        assertFalse(redacted.contains("/data/user/0"))
        assertFalse(redacted.contains("alice@example.com"))
        assertFalse(redacted.contains("13800138000"))
        assertTrue(redacted.contains("<path>"))
        assertTrue(redacted.contains("<email>"))
        assertTrue(redacted.contains("<phone>"))
        assertTrue(redacted.contains("at com.miaowmiaow.Foo.bar(Foo.kt:123)"))
    }

    @Test
    fun `redaction is idempotent and preserves null and empty`() {
        val raw = "token=secret https://a.com/x?y=1 /data/user/0/a/b"
        val once = redactor.redact(raw)
        val twice = redactor.redact(once)

        assertEquals(once, twice)
        assertNull(redactor.redact(null))
        assertEquals("", redactor.redact(""))
    }

    @Test
    fun `truncates by utf8 bytes without splitting multibyte chars`() {
        val raw = "a" + "中".repeat(100) + "尾"
        val truncated = redactor.truncateUtf8(raw, 30)

        assertTrue(truncated.endsWith("…<truncated>"))
        assertFalse(truncated.contains("�"))
        val head = truncated.substringBefore("\n…<truncated>")
        assertTrue(head.toByteArray(Charsets.UTF_8).size <= 30)
        assertEquals(raw, redactor.truncateUtf8(raw, 1024))
        assertEquals("\n…<truncated>", redactor.truncateUtf8("abc", 0))
    }

    @Test
    fun `redact and truncate applies both rules`() {
        val raw = "token=secret " + "x".repeat(200)
        val result = redactor.redactAndTruncate(raw, 64).orEmpty()

        assertFalse(result.contains("secret"))
        assertTrue(result.endsWith("…<truncated>"))
        assertNull(redactor.redactAndTruncate(null, 64))
    }
}

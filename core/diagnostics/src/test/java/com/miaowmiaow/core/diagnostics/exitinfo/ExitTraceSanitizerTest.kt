package com.miaowmiaow.core.diagnostics.exitinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitTraceSanitizerTest {

    @Test
    fun `extracts printable runs and filters protobuf binary noise`() {
        val bytes = byteArrayOf(
            0x08, 0x01, 0x12, 0x20, 0x00, 0x01,
            *"com.miaowmiaow.fragment.project".toByteArray(),
            0x00, 0x02, 0x03,
            *"SIGSEGV".toByteArray(),
            0x7F, 0x01,
            *"at com.miaowmiaow.Foo.bar(Foo.kt:12)".toByteArray(),
            0x00,
            *"abc".toByteArray(),
            0x00,
        )

        val extracted = ExitTraceSanitizer.extract(bytes)

        assertTrue(extracted!!.contains("com.miaowmiaow.fragment.project"))
        assertTrue(extracted.contains("SIGSEGV"))
        assertTrue(extracted.contains("at com.miaowmiaow.Foo.bar(Foo.kt:12)"))
        assertFalse(extracted.contains("\u0000"))
        assertFalse(extracted.contains("abc"))
    }

    @Test
    fun `returns null for empty or all binary input`() {
        assertNull(ExitTraceSanitizer.extract(ByteArray(0)))
        assertNull(ExitTraceSanitizer.extract(byteArrayOf(0x00, 0x01, 0x02, 0x7F, 0xFF.toByte())))
        assertEquals("INFO startup", ExitTraceSanitizer.extract("INFO startup".toByteArray()))
    }
}

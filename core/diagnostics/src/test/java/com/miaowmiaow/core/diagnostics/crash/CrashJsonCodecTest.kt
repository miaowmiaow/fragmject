package com.miaowmiaow.core.diagnostics.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.miaowmiaow.core.diagnostics.redaction.CrashRedactor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrashJsonCodecTest {

    private val codec = CrashJsonCodec()
    private val redactor = CrashRedactor()
    private val appInfo = CrashAppInfo("1.6.0", 160L, "release", "abc123")

    @Test
    fun `round trips java crash envelope with special characters`() {
        val envelope = javaEnvelope(
            message = "line1\n\"quoted\" \\ token=<redacted> 中文",
            stack = "java.lang.IllegalStateException: boom\n\tat a.b.c(SourceFile:1)\n",
        )

        val decoded = codec.decode(codec.encode(envelope))

        assertEquals(envelope, decoded)
    }

    @Test
    fun `round trips exit info envelope with null trace`() {
        val envelope = CrashEnvelope(
            crashId = "exit-1",
            capturedAtMillis = 1_700_000_000_000L,
            source = CrashSource.EXIT_INFO,
            kind = CrashKind.NATIVE,
            app = appInfo,
            device = CrashDeviceInfo("Google", "Pixel", 36, listOf("arm64-v8a")),
            process = CrashProcessInfo("com.miaowmiaow.app", 4321, "exit_info", -1L, foreground = false),
            exitInfo = CrashExitInfo("CRASH_NATIVE", 0, "native crash", 1_700_000_000_000L, null),
        )

        val decoded = codec.decode(codec.encode(envelope))

        assertEquals(envelope, decoded)
        assertNull(decoded.exception)
        assertNull(decoded.exitInfo?.trace)
    }

    @Test
    fun `preserves empty message and null exception fields`() {
        val envelope = javaEnvelope(message = "", stack = null)

        val decoded = codec.decode(codec.encode(envelope))

        assertEquals("", decoded.exception?.message)
        assertNull(decoded.exception?.stack)
    }

    @Test
    fun `rejects malformed json unsupported schema and missing fields`() {
        assertThrows(CrashFormatException::class.java) { codec.decode("not json") }
        assertThrows(CrashFormatException::class.java) { codec.decode("{\"schema\":2}") }
        assertThrows(CrashFormatException::class.java) { codec.decode("{\"schema\":1}") }
        val missingKind = codec.encode(javaEnvelope()).replace("\"kind\":\"JAVA\",", "")
        assertThrows(CrashFormatException::class.java) { codec.decode(missingKind) }
    }

    @Test
    fun `rejects encoded envelope above max file bytes`() {
        val huge = javaEnvelope(stack = "x".repeat(CrashStorageKeys.MAX_FILE_BYTES + 100))

        assertThrows(CrashFormatException::class.java) { codec.encode(huge) }
    }

    @Test
    fun `bounded encoder shrinks oversized envelope and keeps it decodable`() {
        val huge = javaEnvelope(
            message = "m".repeat(20_000),
            stack = "s".repeat(CrashStorageKeys.MAX_FILE_BYTES),
        )

        val json = CrashEnvelopeEncoder.encodeWithinLimit(huge, codec, redactor)

        assertNotNull(json)
        assertTrue(json!!.toByteArray(Charsets.UTF_8).size <= CrashStorageKeys.MAX_FILE_BYTES)
        val decoded = codec.decode(json)
        assertEquals(huge.crashId, decoded.crashId)
        assertEquals(huge.app, decoded.app)
    }

    @Test
    fun `formatter includes build id stack and exit trace`() {
        val text = CrashReportFormatter.format(javaEnvelope())
        assertTrue(text.contains("构建标识: abc123"))
        assertTrue(text.contains("Java 未捕获异常"))
        assertTrue(text.contains("--- 堆栈 ---"))
        assertTrue(text.contains("at a.b.c(SourceFile:1)"))

        val exitText = CrashReportFormatter.format(
            CrashEnvelope(
                crashId = "exit-2",
                capturedAtMillis = 1_700_000_000_000L,
                source = CrashSource.EXIT_INFO,
                kind = CrashKind.ANR,
                app = appInfo,
                device = CrashDeviceInfo("Google", "Pixel", 36, emptyList()),
                process = CrashProcessInfo("com.miaowmiaow.app", 1, "exit_info", -1L, foreground = true),
                exitInfo = CrashExitInfo("ANR", 0, "Input dispatching timed out", 1L, "main thread trace"),
            ),
        )
        assertTrue(exitText.contains("ANR"))
        assertFalse(exitText.contains("--- 堆栈 ---"))
        assertTrue(exitText.contains("--- 退出轨迹 ---"))
        assertTrue(exitText.contains("main thread trace"))
    }

    private fun javaEnvelope(
        message: String? = "boom",
        stack: String? = "java.lang.IllegalStateException: boom\n\tat a.b.c(SourceFile:1)",
    ): CrashEnvelope = CrashEnvelope(
        crashId = "crash-1",
        capturedAtMillis = 1_700_000_000_000L,
        source = CrashSource.JAVA,
        kind = CrashKind.JAVA,
        app = appInfo,
        device = CrashDeviceInfo("Xiaomi", "2211133C", 36, listOf("arm64-v8a", "armeabi-v7a")),
        process = CrashProcessInfo("com.miaowmiaow.app", 1234, "main", 2L, foreground = true),
        exception = CrashExceptionInfo("java.lang.IllegalStateException", message, stack),
    )
}

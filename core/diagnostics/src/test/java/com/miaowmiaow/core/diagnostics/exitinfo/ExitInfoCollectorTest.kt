package com.miaowmiaow.core.diagnostics.exitinfo

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import com.miaowmiaow.core.diagnostics.crash.CrashAppInfo
import com.miaowmiaow.core.diagnostics.crash.CrashDeviceInfo
import com.miaowmiaow.core.diagnostics.crash.CrashEnvelope
import com.miaowmiaow.core.diagnostics.crash.CrashExceptionInfo
import com.miaowmiaow.core.diagnostics.crash.CrashJsonCodec
import com.miaowmiaow.core.diagnostics.crash.CrashKind
import com.miaowmiaow.core.diagnostics.crash.CrashProcessInfo
import com.miaowmiaow.core.diagnostics.crash.CrashSource
import com.miaowmiaow.core.diagnostics.crash.CrashStorageKeys
import com.miaowmiaow.core.diagnostics.redaction.CrashRedactor
import com.miaowmiaow.core.diagnostics.store.CrashFileStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExitInfoCollectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val appInfo = CrashAppInfo("1.6.0", 160L, "release", "build-1")
    private val deviceInfo = CrashDeviceInfo("Google", "Pixel", 36, listOf("arm64-v8a"))
    private val processName = "com.miaowmiaow.app"
    private val codec = CrashJsonCodec()
    private val redactor = CrashRedactor()
    private var now = 1_700_000_000_000L
    private lateinit var store: CrashFileStore

    @Before
    fun setUp() {
        val root = File(tempFolder.root, "diagnostics")
        store = CrashFileStore(root) { now }
        store.ensureInitialized()
    }

    @Test
    fun `maps only crash native and anr for own process`() {
        now += 1_000L
        val baseline = 1_700_000_000_000L
        val records = listOf(
            record(ApplicationExitInfo.REASON_CRASH, baseline + 10L, pid = 1),
            record(ApplicationExitInfo.REASON_CRASH_NATIVE, baseline + 20L, pid = 2),
            record(ApplicationExitInfo.REASON_ANR, baseline + 30L, pid = 3),
            record(ApplicationExitInfo.REASON_SIGNALED, baseline + 40L, pid = 4),
            record(ApplicationExitInfo.REASON_LOW_MEMORY, baseline + 50L, pid = 5),
            record(ApplicationExitInfo.REASON_USER_REQUESTED, baseline + 60L, pid = 6),
            record(ApplicationExitInfo.REASON_CRASH, baseline + 70L, pid = 7, processName = "other.process"),
        )

        collector(records).collect()

        val decoded = decodedEnvelopes()
        assertEquals(3, decoded.size)
        assertEquals(
            setOf(CrashKind.JAVA, CrashKind.NATIVE, CrashKind.ANR),
            decoded.map { it.kind }.toSet(),
        )
        assertTrue(decoded.all { it.source == CrashSource.EXIT_INFO })
        assertTrue(decoded.all { it.process.name == processName })
    }

    @Test
    fun `skips records at or before baseline`() {
        val baseline = 1_700_000_000_000L
        val records = listOf(
            record(ApplicationExitInfo.REASON_CRASH, baseline, pid = 1),
            record(ApplicationExitInfo.REASON_CRASH, baseline - 1L, pid = 2),
            record(ApplicationExitInfo.REASON_CRASH, baseline + 1L, pid = 3),
        )

        collector(records).collect()

        val decoded = decodedEnvelopes()
        assertEquals(1, decoded.size)
        assertEquals(3, decoded.single().process.pid)
    }

    @Test
    fun `dedupes exit info when java handler record exists in window`() {
        val baseline = 1_700_000_000_000L
        val javaCrash = CrashEnvelope(
            crashId = "java-1",
            capturedAtMillis = baseline + 1_000L,
            source = CrashSource.JAVA,
            kind = CrashKind.JAVA,
            app = appInfo,
            device = deviceInfo,
            process = CrashProcessInfo(processName, 42, "main", 2L, foreground = true),
            exception = CrashExceptionInfo("java.lang.RuntimeException", "boom", "stack"),
        )
        store.writeCrash(javaCrash, codec.encode(javaCrash))
        val records = listOf(
            record(ApplicationExitInfo.REASON_CRASH, baseline + 1_005L, pid = 42),
            record(ApplicationExitInfo.REASON_CRASH, baseline + 30_000L, pid = 42),
        )

        collector(records).collect()

        val decoded = decodedEnvelopes()
        assertEquals(2, decoded.size)
        assertEquals(1, decoded.count { it.source == CrashSource.JAVA })
        assertEquals(1, decoded.count { it.source == CrashSource.EXIT_INFO })
        assertEquals(baseline + 30_000L, decoded.first { it.source == CrashSource.EXIT_INFO }.capturedAtMillis)
    }

    @Test
    fun `does not backfill exits from disabled period after re-enable`() {
        store.setCaptureEnabled(false)
        now += 10_000L
        val enabledAt = now
        store.setCaptureEnabled(true)
        now += 1_000L
        val records = listOf(
            record(ApplicationExitInfo.REASON_CRASH, enabledAt - 5_000L, pid = 1),
            record(ApplicationExitInfo.REASON_CRASH, enabledAt + 500L, pid = 2),
        )

        collector(records).collect()

        val decoded = decodedEnvelopes()
        assertEquals(1, decoded.size)
        assertEquals(2, decoded.single().process.pid)
    }

    @Test
    fun `does nothing while capture disabled`() {
        val baseline = 1_700_000_000_000L
        store.setCaptureEnabled(false)

        collector(listOf(record(ApplicationExitInfo.REASON_CRASH, baseline + 100L, pid = 1))).collect()

        assertTrue(decodedEnvelopes().isEmpty())
        assertFalse(store.isCaptureEnabled())
    }

    @Test
    fun `redacts and truncates description and trace then advances scan cursor`() {
        val baseline = 1_700_000_000_000L
        now = baseline + 5_000L
        val trace = "token=secret https://example.com/a?token=1 " + "x".repeat(CrashStorageKeys.MAX_EXIT_TRACE_BYTES + 100)
        val records = listOf(
            record(
                reason = ApplicationExitInfo.REASON_ANR,
                timestamp = baseline + 100L,
                pid = 9,
                description = "failed for alice@example.com password=hunter2",
                trace = trace,
            ),
        )

        collector(records).collect()

        val envelope = decodedEnvelopes().single()
        val exit = envelope.exitInfo!!
        assertEquals("ANR", exit.reason)
        assertFalse(exit.description.orEmpty().contains("alice@example.com"))
        assertFalse(exit.description.orEmpty().contains("hunter2"))
        assertTrue(exit.description.orEmpty().contains("<redacted>"))
        assertFalse(exit.trace.orEmpty().contains("secret"))
        assertTrue(exit.trace.orEmpty().endsWith("…<truncated>"))
        assertEquals(baseline + 5_000L, store.readState()?.lastScanAtMillis)
    }

    private fun collector(records: List<ExitInfoRecord>): ExitInfoCollector = ExitInfoCollector(
        store = store,
        codec = codec,
        redactor = redactor,
        appInfo = appInfo,
        deviceInfo = deviceInfo,
        processName = processName,
        clock = { now },
        source = object : ExitInfoSource {
            override fun read(): List<ExitInfoRecord> = records
        },
    )

    private fun decodedEnvelopes(): List<CrashEnvelope> =
        store.listCrashFiles().map { codec.decode(it.readText()) }

    private fun record(
        reason: Int,
        timestamp: Long,
        pid: Int,
        processName: String? = this.processName,
        description: String? = "exit",
        trace: String? = "trace",
    ): ExitInfoRecord = ExitInfoRecord(
        reason = reason,
        status = 0,
        description = description,
        timestampMillis = timestamp,
        pid = pid,
        processName = processName,
        importance = 100,
        trace = trace,
    )
}

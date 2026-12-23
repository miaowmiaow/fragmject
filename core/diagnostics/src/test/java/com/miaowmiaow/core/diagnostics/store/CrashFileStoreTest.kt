package com.miaowmiaow.core.diagnostics.store

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import com.miaowmiaow.core.diagnostics.crash.CrashAppInfo
import com.miaowmiaow.core.diagnostics.crash.CrashDeviceInfo
import com.miaowmiaow.core.diagnostics.crash.CrashEnvelope
import com.miaowmiaow.core.diagnostics.crash.CrashExceptionInfo
import com.miaowmiaow.core.diagnostics.crash.CrashKind
import com.miaowmiaow.core.diagnostics.crash.CrashProcessInfo
import com.miaowmiaow.core.diagnostics.crash.CrashSource
import com.miaowmiaow.core.diagnostics.crash.CrashStorageKeys

class CrashFileStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private var now = 1_700_000_000_000L
    private lateinit var rootDir: File
    private lateinit var store: CrashFileStore

    @Before
    fun setUp() {
        rootDir = File(tempFolder.root, "diagnostics")
        store = CrashFileStore(rootDir) { now }
    }

    @After
    fun tearDown() {
        tempFolder.root.deleteRecursively()
    }

    @Test
    fun `initialize writes baseline once and keeps it on second call`() {
        store.ensureInitialized()
        val first = store.readState()
        assertNotNull(first)
        assertEquals(now, first?.lastScanAtMillis)
        assertEquals(now, first?.captureResumedAtMillis)

        now += 5_000L
        store.ensureInitialized()

        assertEquals(first, store.readState())
    }

    @Test
    fun `write creates complete file and disabled marker blocks writing`() {
        store.ensureInitialized()
        val envelope = envelope(capturedAt = now)

        assertTrue(store.writeCrash(envelope, "{\"ok\":true}"))
        assertEquals(1, store.listCrashFiles().size)
        assertEquals("{\"ok\":true}", store.listCrashFiles().single().readText())

        store.setCaptureEnabled(false)
        assertFalse(store.isCaptureEnabled())
        assertFalse(store.writeCrash(envelope, "{\"ok\":true}"))
        assertTrue(store.listCrashFiles().isEmpty())
    }

    @Test
    fun `disable deletes files and state keeps cleanup marker then enable cleans before baseline`() {
        store.ensureInitialized()
        store.writeCrash(envelope(capturedAt = now), "{}")
        val disabledAt = now

        assertTrue(store.setCaptureEnabled(false))

        assertFalse(store.isCaptureEnabled())
        assertTrue(store.listCrashFiles().isEmpty())
        assertNull(store.readState())
        assertTrue(File(rootDir, CrashStorageKeys.CLEANUP_PENDING_MARKER).exists())

        // 模拟关闭瞬间已通过 marker 检查的在途崩溃写入：残留文件在下次启动或重开时被清掉。
        File(File(rootDir, CrashStorageKeys.CRASHES_DIR), "crash-1-1-race.json").writeText("{}")
        now += 10_000L
        store.onStartupBackground()
        assertTrue(store.listCrashFiles().isEmpty())
        assertFalse(store.isCaptureEnabled())

        now += 5_000L
        assertTrue(store.setCaptureEnabled(true))
        assertTrue(store.isCaptureEnabled())
        assertFalse(File(rootDir, CrashStorageKeys.CLEANUP_PENDING_MARKER).exists())
        val state = store.readState()
        assertEquals(disabledAt + 15_000L, state?.lastScanAtMillis)
        assertEquals(disabledAt + 15_000L, state?.captureResumedAtMillis)
    }

    @Test
    fun `enabling when already enabled does not reset scan baseline`() {
        store.ensureInitialized()
        val baseline = store.readState()
        now += 1_000L
        store.advanceLastScanAt(now)
        val advanced = store.readState()

        assertTrue(store.setCaptureEnabled(true))

        assertEquals(advanced, store.readState())
        assertFalse(baseline == store.readState())
    }

    @Test
    fun `clear files advances scan cursor but preserves capture baseline`() {
        store.ensureInitialized()
        val baseline = store.readState()
        store.writeCrash(envelope(capturedAt = now), "{}")
        now += 3_000L

        assertTrue(store.clearCrashFilesAndAdvanceScan())

        assertTrue(store.listCrashFiles().isEmpty())
        val state = store.readState()
        assertEquals(baseline?.captureResumedAtMillis, state?.captureResumedAtMillis)
        assertEquals(now, state?.lastScanAtMillis)
        assertTrue(store.isCaptureEnabled())
    }

    @Test
    fun `startup prunes quota and stale tmp but keeps fresh tmp`() {
        store.ensureInitialized()
        repeat(35) { index ->
            store.writeCrash(envelope(capturedAt = now - index * 1_000L, crashId = "id-$index"), "{}")
        }
        val crashesDir = File(rootDir, CrashStorageKeys.CRASHES_DIR)
        val oldTmp = File(crashesDir, "old.tmp").apply { writeText("x") }
        val freshTmp = File(crashesDir, "fresh.tmp").apply { writeText("x") }
        oldTmp.setLastModified(now - CrashStorageKeys.STALE_TMP_AGE_MILLIS - 1_000L)
        freshTmp.setLastModified(now)

        store.onStartupBackground()

        assertEquals(CrashStorageKeys.MAX_CRASH_FILES, store.listCrashFiles().size)
        assertFalse(oldTmp.exists())
        assertTrue(freshTmp.exists())
        assertFalse(store.listCrashFiles().any { it.name.contains("id-34") })
    }

    @Test
    fun `resolve rejects path traversal and non crash names`() {
        store.ensureInitialized()
        assertTrue(store.writeCrash(envelope(), "{}"))
        val validName = store.listCrashFiles().single().name

        assertNotNull(store.resolveCrashFile(validName))
        assertNull(store.resolveCrashFile("../$validName"))
        assertNull(store.resolveCrashFile("/tmp/$validName"))
        assertNull(store.resolveCrashFile("state.properties"))
        assertNull(store.resolveCrashFile(validName.removeSuffix(".json") + ".tmp"))
    }

    @Test
    fun `advance scan is ignored while capture disabled`() {
        store.ensureInitialized()
        store.setCaptureEnabled(false)

        assertFalse(store.advanceLastScanAt(now + 5_000L))

        assertNull(store.readState())
    }

    private fun envelope(
        capturedAt: Long = now,
        crashId: String = "crash-1",
    ): CrashEnvelope = CrashEnvelope(
        crashId = crashId,
        capturedAtMillis = capturedAt,
        source = CrashSource.JAVA,
        kind = CrashKind.JAVA,
        app = CrashAppInfo("1.6.0", 160L, "release", "build-1"),
        device = CrashDeviceInfo("Google", "Pixel", 36, listOf("arm64-v8a")),
        process = CrashProcessInfo("com.miaowmiaow.app", 123, "main", 2L, foreground = true),
        exception = CrashExceptionInfo("java.lang.RuntimeException", "boom", "stack"),
    )
}

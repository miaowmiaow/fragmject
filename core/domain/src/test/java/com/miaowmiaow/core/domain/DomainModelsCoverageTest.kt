package com.miaowmiaow.core.domain

import com.miaowmiaow.core.domain.diagnostics.DiagnosticsCrashKind
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsCrashSource
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsLog
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsLogDetail
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsState
import com.miaowmiaow.core.domain.repository.DownloadResource
import com.miaowmiaow.core.domain.result.SimpleResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 领域数据模型的构造 / copy / 默认值覆盖，避免只被其他模块间接使用时在本模块覆盖率统计中成为盲区。
 */
class DomainModelsCoverageTest {

    @Test
    fun `diagnostics models expose defaults accessors and copy`() {
        val state = DiagnosticsState()
        assertTrue(state.captureEnabled)
        assertTrue(state.logs.isEmpty())
        assertEquals(0L, state.totalBytes)
        assertFalse(state.loadFailed)

        val log = DiagnosticsLog(
            id = "crash-1.json",
            capturedAtMillis = 1_700_000_000_000L,
            source = DiagnosticsCrashSource.EXIT_INFO,
            kind = DiagnosticsCrashKind.NATIVE,
            exceptionClass = "java.lang.IllegalStateException",
            sizeBytes = 2048L,
        )
        val updated = state.copy(
            captureEnabled = false,
            logs = listOf(log),
            totalBytes = 2048L,
            loadFailed = true,
        )
        assertEquals(listOf(log), updated.logs)
        assertEquals(2048L, updated.totalBytes)
        assertFalse(updated.captureEnabled)
        assertTrue(updated.loadFailed)
        assertEquals("crash-1.json", log.id)
        assertEquals(1_700_000_000_000L, log.capturedAtMillis)
        assertEquals(DiagnosticsCrashSource.EXIT_INFO, log.source)
        assertEquals(DiagnosticsCrashKind.NATIVE, log.kind)
        assertEquals("java.lang.IllegalStateException", log.exceptionClass)
        assertEquals(2048L, log.sizeBytes)

        val detail = DiagnosticsLogDetail(
            id = "crash-1.json",
            previewText = "preview",
            jsonText = "{}",
        )
        val detailCopy = detail.copy(previewText = "updated")
        assertEquals("crash-1.json", detailCopy.id)
        assertEquals("updated", detailCopy.previewText)
        assertEquals("{}", detailCopy.jsonText)
        assertEquals(detail, detail.copy())
    }

    @Test
    fun `download resource defaults expose empty headers and copy`() {
        val resource = DownloadResource(SimpleResult(success = true))
        assertTrue(resource.result.success)
        assertTrue(resource.responseHeaders.isEmpty())
        val withHeaders = resource.copy(responseHeaders = mapOf("Content-Type" to "text/html"))
        assertEquals("text/html", withHeaders.responseHeaders["Content-Type"])
        assertEquals(resource.result, withHeaders.result)
    }
}

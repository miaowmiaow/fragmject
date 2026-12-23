package com.miaowmiaow.feature.diagnostics.ui

import com.miaowmiaow.core.domain.diagnostics.DiagnosticsCrashKind
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsCrashSource
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsLog
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsLogDetail
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsRepository
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsState
import com.miaowmiaow.core.domain.result.SimpleResult
import com.miaowmiaow.core.testing.MainDispatcherRule
import com.miaowmiaow.core.ui.text.UiText
import com.miaowmiaow.feature.diagnostics.impl.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class DiagnosticsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `init refreshes repository and exposes state`() = runTest {
        val repository = FakeDiagnosticsRepository()
        repository.stateValue.value = sampleState()

        val viewModel = DiagnosticsViewModel(repository)

        assertEquals(1, repository.refreshCalls)
        assertEquals(sampleState(), viewModel.state.value)
    }

    @Test
    fun `setCaptureEnabled forwards and reports failure`() = runTest {
        val repository = FakeDiagnosticsRepository()
        val viewModel = DiagnosticsViewModel(repository)

        viewModel.setCaptureEnabled(false)
        assertEquals(listOf(false), repository.captureChanges)
        assertFalse(repository.stateValue.value.captureEnabled)

        repository.setResult = SimpleResult(success = false)
        viewModel.setCaptureEnabled(true)
        val event = viewModel.effects.first()

        assertTrue(event is DiagnosticsUiEffect.ShowMessage)
        assertEquals(UiText.res(R.string.user_diagnostics_toggle_failed), (event as DiagnosticsUiEffect.ShowMessage).message)
    }

    @Test
    fun `clearAll reports success and failure messages`() = runTest {
        val repository = FakeDiagnosticsRepository()
        val viewModel = DiagnosticsViewModel(repository)

        viewModel.clearAll()
        assertEquals(
            DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_clear_success)),
            viewModel.effects.first(),
        )
        assertTrue(repository.stateValue.value.logs.isEmpty())

        repository.clearResult = SimpleResult(success = false)
        viewModel.clearAll()
        assertEquals(
            DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_clear_failed)),
            viewModel.effects.first(),
        )
    }

    @Test
    fun `openDetail loads detail and dismiss clears it`() = runTest {
        val repository = FakeDiagnosticsRepository()
        val viewModel = DiagnosticsViewModel(repository)

        viewModel.openDetail("log-1")
        assertEquals(repository.detail, viewModel.detail.value)

        viewModel.dismissDetail()
        assertNull(viewModel.detail.value)

        repository.detail = null
        viewModel.openDetail("missing")
        assertEquals(
            DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_read_failed)),
            viewModel.effects.first(),
        )
        assertNull(viewModel.detail.value)
    }

    @Test
    fun `repository exceptions map to failure messages instead of crashing`() = runTest {
        val repository = FakeDiagnosticsRepository().apply {
            setFailure = IOException("set failed")
            clearFailure = IOException("clear failed")
            detailFailure = IOException("read failed")
        }
        val viewModel = DiagnosticsViewModel(repository)

        viewModel.setCaptureEnabled(false)
        assertEquals(
            DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_toggle_failed)),
            viewModel.effects.first(),
        )

        viewModel.clearAll()
        assertEquals(
            DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_clear_failed)),
            viewModel.effects.first(),
        )

        viewModel.openDetail("log-1")
        assertEquals(
            DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_read_failed)),
            viewModel.effects.first(),
        )
        assertNull(viewModel.detail.value)
    }

    @Test
    fun `cancellation from repository is rethrown without failure message`() = runTest {
        val repository = FakeDiagnosticsRepository().apply {
            setFailure = CancellationException("cancelled")
            clearFailure = CancellationException("cancelled")
            detailFailure = CancellationException("cancelled")
        }
        val viewModel = DiagnosticsViewModel(repository)

        viewModel.setCaptureEnabled(false)
        viewModel.clearAll()
        viewModel.openDetail("log-1")

        assertNull(withTimeoutOrNull(100) { viewModel.effects.first() })
        assertNull(viewModel.detail.value)
    }

    @Test
    fun `refresh failure emits load failed message and exposes loadFailed flag`() = runTest {
        val repository = FakeDiagnosticsRepository()
        val viewModel = DiagnosticsViewModel(repository)

        repository.stateValue.update { it.copy(loadFailed = true) }
        assertEquals(true, withTimeoutOrNull(1_000) { viewModel.loadFailed.first { it } })

        repository.refreshFailure = IOException("refresh failed")
        viewModel.refresh()
        assertEquals(
            DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_load_failed)),
            viewModel.effects.first(),
        )
    }

    @Test
    fun `refresh cancellation is rethrown without failure message`() = runTest {
        val repository = FakeDiagnosticsRepository().apply {
            refreshFailure = CancellationException("cancelled")
        }
        val viewModel = DiagnosticsViewModel(repository)

        assertNull(withTimeoutOrNull(100) { viewModel.effects.first() })
    }

    private fun sampleState(): DiagnosticsState = DiagnosticsState(
        captureEnabled = true,
        logs = listOf(
            DiagnosticsLog(
                id = "crash-1.json",
                capturedAtMillis = 1_700_000_000_000L,
                source = DiagnosticsCrashSource.JAVA,
                kind = DiagnosticsCrashKind.JAVA,
                exceptionClass = "java.lang.IllegalStateException",
                sizeBytes = 2048L,
            ),
        ),
        totalBytes = 2048L,
    )

    private class FakeDiagnosticsRepository : DiagnosticsRepository {
        val stateValue = MutableStateFlow(DiagnosticsState())
        override val state: StateFlow<DiagnosticsState> = stateValue
        var refreshCalls = 0
        var refreshFailure: Throwable? = null
        var setResult = SimpleResult(success = true)
        var clearResult = SimpleResult(success = true)
        var setFailure: Throwable? = null
        var clearFailure: Throwable? = null
        var detailFailure: Throwable? = null
        var detail: DiagnosticsLogDetail? = DiagnosticsLogDetail(
            id = "log-1",
            previewText = "preview",
            jsonText = "{}",
        )
        val captureChanges = mutableListOf<Boolean>()

        override suspend fun refresh() {
            refreshCalls++
            refreshFailure?.let { throw it }
        }

        override suspend fun setCaptureEnabled(enabled: Boolean): SimpleResult {
            setFailure?.let { throw it }
            captureChanges += enabled
            if (setResult.success) stateValue.update { it.copy(captureEnabled = enabled) }
            return setResult
        }

        override suspend fun clearAll(): SimpleResult {
            clearFailure?.let { throw it }
            if (clearResult.success) stateValue.update { it.copy(logs = emptyList(), totalBytes = 0L) }
            return clearResult
        }

        override suspend fun readDetail(id: String): DiagnosticsLogDetail? {
            detailFailure?.let { throw it }
            return detail
        }
    }
}

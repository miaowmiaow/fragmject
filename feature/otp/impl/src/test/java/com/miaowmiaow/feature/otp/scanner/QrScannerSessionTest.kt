package com.miaowmiaow.feature.otp.scanner

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrScannerSessionTest {

    private val state = QrScannerSession(CameraPermissionStatus.DENIED) {}

    @Test
    fun `permission granted maps to GRANTED`() {
        assertFalse(state.hasPermissionResult)

        state.onPermissionResult(granted = true, permanentlyDenied = false)

        assertTrue(state.hasPermissionResult)
        assertEquals(CameraPermissionStatus.GRANTED, state.permissionStatus)
        assertTrue(state.permissionStatus.isGranted)
    }

    @Test
    fun `denied with rationale available maps to DENIED`() {
        state.onPermissionResult(granted = false, permanentlyDenied = false)

        assertEquals(CameraPermissionStatus.DENIED, state.permissionStatus)
    }

    @Test
    fun `denied after do-not-ask maps to PERMANENTLY_DENIED`() {
        state.onPermissionResult(granted = false, permanentlyDenied = true)

        assertEquals(CameraPermissionStatus.PERMANENTLY_DENIED, state.permissionStatus)
    }

    @Test
    fun `resume refresh recovers granted and keeps permanent denial`() {
        state.onPermissionResult(granted = false, permanentlyDenied = true)

        state.onPermissionRefreshed(CameraPermissionStatus.DENIED)
        assertEquals(CameraPermissionStatus.PERMANENTLY_DENIED, state.permissionStatus)

        state.onPermissionRefreshed(CameraPermissionStatus.GRANTED)
        assertEquals(CameraPermissionStatus.GRANTED, state.permissionStatus)
    }

    @Test
    fun `restart re-enables scanning and bumps token`() {
        state.onScanDelivered()
        assertFalse(state.isScanning)

        val before = state.restartToken
        state.restart()

        assertTrue(state.isScanning)
        assertEquals(before + 1, state.restartToken)
    }

    @Test
    fun `camera error is emitted and stops scanning`() = runTest {
        state.onCameraError("camera is busy")

        assertEquals("camera is busy", state.cameraErrors.first())
        assertFalse(state.isScanning)
    }

    @Test
    fun `duplicate camera error messages are emitted separately`() = runTest {
        state.onCameraError("camera is busy")
        state.onCameraError("camera is busy")

        assertEquals("camera is busy", state.cameraErrors.first())
        assertEquals("camera is busy", state.cameraErrors.first())
    }

    @Test
    fun `restart discards pending camera errors`() = runTest {
        state.onCameraError("camera is busy")

        state.restart()

        assertTrue(state.isScanning)
        assertNull(withTimeoutOrNull(100) { state.cameraErrors.first() })
    }

    @Test
    fun `request permission bumps token once per call`() {
        val before = state.permissionRequestToken

        state.requestPermission()
        state.requestPermission()

        assertEquals(before + 2, state.permissionRequestToken)
    }

    @Test
    fun `open settings delegates to injected action`() {
        var opened = 0
        val session = QrScannerSession(CameraPermissionStatus.DENIED) { opened++ }

        session.openAppSettings()

        assertEquals(1, opened)
    }

    @Test
    fun `scan started re-enables scanning flag`() {
        state.onScanDelivered()
        assertFalse(state.isScanning)

        state.onScanStarted()

        assertTrue(state.isScanning)
    }
}

package com.example.fragmject.feature.authenticator.model

import com.example.fragmject.core.domain.otp.OtpAccount
import com.example.fragmject.core.domain.otp.OtpType
import com.example.fragmject.feature.authenticator.utils.SystemClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthenticatorModelEdgeCaseTest {

    @Test
    fun `otp code item formats 6 and 8 digit codes and defaults`() {
        val totp = OtpCodeItem(OtpAccount(id = 1, secret = "S", type = OtpType.TOTP), "396822", 30_000L)
        val hotp = OtpCodeItem(OtpAccount(id = 2, secret = "S", type = OtpType.HOTP), "12345678", 30_000L)
        val other = OtpCodeItem(OtpAccount(id = 3, secret = "S"), "ERR", 30_000L)

        assertTrue(totp.isTimeBased)
        assertEquals("396 822", totp.displayCode)
        assertFalse(hotp.isTimeBased)
        assertEquals("1234 5678", hotp.displayCode)
        assertEquals("ERR", other.displayCode)
    }

    @Test
    fun `scan state error carries message and system clock returns now`() {
        val error = ScanState.Error("无法识别")
        assertEquals("无法识别", error.message)
        assertTrue(ScanState.Scanning is ScanState)
        assertTrue(ScanState.Detected is ScanState)
        assertTrue(ScanState.Success is ScanState)
        assertTrue(SystemClock.nowMillis() > 0L)
    }
}

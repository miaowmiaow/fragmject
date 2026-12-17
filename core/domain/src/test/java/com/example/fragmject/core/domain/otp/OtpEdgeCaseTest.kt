package com.example.fragmject.core.domain.otp

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * OTP 边界路径：批量导出编码、protobuf 多字节 varint / 未知 wire type、枚举兜底与参数校验。
 */
class OtpEdgeCaseTest {

    private val secret = "JBSWY3DPEHPK3PXP"

    @Test
    fun `generate uses default batch id and round trips hotp with eight digits`() {
        val account = OtpAccount(
            issuer = "",
            accountName = "acct",
            secret = secret,
            algorithm = OtpAlgorithm.SHA512,
            digits = 8,
            type = OtpType.HOTP,
            counter = 300,
        )

        val uris = OtpMigrationUri.generate(listOf(account))

        assertEquals(1, uris.size)
        val parsed = OtpMigrationUri.parse(uris.single()).single()
        assertEquals("acct", parsed.accountName)
        assertEquals("", parsed.issuer)
        assertEquals(OtpAlgorithm.SHA512, parsed.algorithm)
        assertEquals(8, parsed.digits)
        assertEquals(OtpType.HOTP, parsed.type)
        assertEquals(300L, parsed.counter)
        assertEquals("acct", parsed.displayIssuer)
    }

    @Test
    fun `generate keeps issuer and skips blank account names`() {
        val valid = OtpAccount(issuer = "ACME", accountName = "alice", secret = secret)
        val blank = OtpAccount(issuer = "ACME", accountName = "  ", secret = secret)

        val uris = OtpMigrationUri.generate(listOf(blank, valid), batchId = 42)

        val parsed = OtpMigrationUri.parse(uris.single()).single()
        assertEquals("ACME", parsed.issuer)
        assertEquals("alice", parsed.accountName)
        assertTrue(OtpMigrationUri.generate(listOf(blank)).isEmpty())
    }

    @Test
    fun `long labels use multi byte varints in both directions`() {
        val longName = "a".repeat(200)
        val longIssuer = "i".repeat(130)
        val account = OtpAccount(issuer = longIssuer, accountName = longName, secret = secret)

        val payload = Base64.getDecoder().decode(
            OtpMigrationUri.generate(listOf(account)).single().substringAfter("data="),
        )

        val parsed = OtpMigrationUri.parse(migrationUri(payload)).single()
        assertEquals(longName, parsed.accountName)
        assertEquals(longIssuer, parsed.issuer)
    }

    @Test
    fun `reads unknown wire types and rejects invalid ones`() {
        val base = Base64.getDecoder().decode(
            OtpMigrationUri.generate(listOf(OtpAccount(accountName = "a", secret = secret)))
                .single()
                .substringAfter("data="),
        )
        val unknownFields = tag(2, 1) + ByteArray(8) + tag(3, 5) + ByteArray(4)

        assertEquals("a", OtpMigrationUri.parse(migrationUri(base + unknownFields)).single().accountName)
        assertTrue(OtpMigrationUri.parse(migrationUri(base + tag(5, 3))).isEmpty())
        assertTrue(OtpMigrationUri.parse(migrationUri(ByteArray(10) { 0x80.toByte() })).isEmpty())
    }

    @Test
    fun `parse ignores payload that only contains unsupported wire types`() {
        assertTrue(OtpMigrationUri.parse(migrationUri(tag(1, 7))).isEmpty())
    }

    @Test
    fun `ordinal lookups fall back to defaults`() {
        assertEquals(OtpAlgorithm.SHA1, OtpAlgorithm.fromOrdinal(-1))
        assertEquals(OtpAlgorithm.SHA1, OtpAlgorithm.fromOrdinal(99))
        assertEquals(OtpAlgorithm.SHA256, OtpAlgorithm.fromOrdinal(1))
        assertEquals(OtpType.HOTP, OtpType.fromOrdinal(0))
        assertEquals(OtpType.TOTP, OtpType.fromOrdinal(99))
        assertEquals(3, OtpAlgorithm.entries.size)
    }

    @Test
    fun `hotp supports defaults and rejects out of range digits`() {
        val rfcSecret = "12345678901234567890".toByteArray(Charsets.US_ASCII)
        assertEquals("755224", Hotp.generate(rfcSecret, 0L))

        try {
            Hotp.generate(rfcSecret, 0L, digits = 11)
            fail("digits 必须在 1..10")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("digits"))
        }
    }

    @Test
    fun `totp remaining millis and invalid period`() {
        assertEquals(30_000L, Totp.remainingMillis(0L))
        assertEquals(29_000L, Totp.remainingMillis(1_000L))
        try {
            Totp.remainingMillis(1_000L, periodSeconds = 0)
            fail("period 必须为正数")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("period"))
        }
    }

    @Test
    fun `otp account display issuer falls back to account name`() {
        assertEquals("alice", OtpAccount(accountName = "alice").displayIssuer)
        assertEquals("ACME", OtpAccount(issuer = "ACME", accountName = "alice").displayIssuer)
        assertFalse(OtpAccount(issuer = " ", accountName = "alice").displayIssuer.isBlank())
    }

    private fun migrationUri(payload: ByteArray): String =
        "otpauth-migration://offline?data=" + Base64.getEncoder().encodeToString(payload)

    private fun tag(field: Int, wireType: Int): ByteArray = varint(((field shl 3) or wireType).toLong())

    private fun varint(value: Long): ByteArray {
        var v = value
        val out = ArrayList<Byte>()
        while (true) {
            val b = (v and 0x7F).toInt()
            v = v ushr 7
            if (v == 0L) {
                out.add(b.toByte())
                break
            }
            out.add((b or 0x80).toByte())
        }
        return out.toByteArray()
    }
}

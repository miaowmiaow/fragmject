package com.miaowmiaow.core.domain.otp

/**
 * 一个 OTP 账户（领域模型）。
 *
 * [secret] 是 Base32 明文密钥，**只允许存在于内存**：持久化前必须加密（阶段 2），
 * 且不得写入日志、崩溃上报或任何明文存储。
 */
data class OtpAccount(
    val id: Long = 0,
    val issuer: String = "",
    val accountName: String = "",
    val secret: String = "",
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = 6,
    val period: Int = 30,
    val type: OtpType = OtpType.TOTP,
    val counter: Long = 0,
    val sortOrder: Int = 0,
    /** 密文解密失败：账户不可读，只能删除（不再生成验证码，也不允许导出）。 */
    val unreadable: Boolean = false,
) {
    /** UI 展示用的发行方：为空时退回账户名。 */
    val displayIssuer: String get() = issuer.ifBlank { accountName }

    /** 是否可以导出：可读、密钥为合法 Base32 且非空、账户名非空。 */
    val isExportable: Boolean
        get() = !unreadable &&
            accountName.isNotBlank() &&
            Base32.decode(secret)?.isNotEmpty() == true
}

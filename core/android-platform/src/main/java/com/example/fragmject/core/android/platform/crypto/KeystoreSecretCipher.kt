package com.example.fragmject.core.android.platform.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * OTP 密钥的静态加密入口：密钥由 Android Keystore 持有，加解密算法委托 [AesGcmCipher]。
 *
 * 密钥材料不导出 Keystore，因此即便数据库文件被导出，也无法离线还原 OTP 密钥。
 *
 * **不绑定用户认证**（`setUserAuthenticationRequired(false)`）：这里只做静态防导出，
 * 设备解锁后本进程即可解密。应用层的生物识别锁在 `feature:authenticator` 的 UI 闸门里，
 * 与本密钥的认证绑定无关——它防的是「手机被他人拿到后打开验证器」，不是密码学边界。
 * 若将来要把密钥绑定到用户认证（`CryptoObject`），必须单独评估生物特征增删导致的
 * Key 失效与存量数据不可解密问题，不能在本类里直接改。
 */
object KeystoreSecretCipher {

    private const val ANDROID_KEY_STORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "fragmject_otp_secret_key"
    private const val KEY_SIZE_BITS = 256

    /** 进程内缓存：Keystore load + getKey 是 Binder 往返，不能每次加解密都做一次。 */
    @Volatile
    private var cachedKey: SecretKey? = null
    private val lock = Any()

    /** 加密明文字符串（UTF-8），返回 IV||密文 的打包字节。 */
    fun encrypt(plain: String): ByteArray =
        AesGcmCipher.encrypt(getOrCreateKey(), plain.toByteArray(Charsets.UTF_8))

    /** 解密 [encrypt] 的输出；密文被篡改时抛出。 */
    fun decrypt(packed: ByteArray): String =
        String(AesGcmCipher.decrypt(getOrCreateKey(), packed), Charsets.UTF_8)

    private fun getOrCreateKey(): SecretKey {
        cachedKey?.let { return it }
        return synchronized(lock) {
            cachedKey?.let { return it }
            val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null)
            val key = existing as? SecretKey ?: generateKey()
            cachedKey = key
            key
        }
    }

    private fun generateKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setKeySize(KEY_SIZE_BITS)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(false)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }
}

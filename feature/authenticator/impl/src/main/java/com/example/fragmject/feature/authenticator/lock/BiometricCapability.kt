package com.example.fragmject.feature.authenticator.lock

/**
 * 设备当前是否具备可用的认证方式（生物识别或设备凭据）。
 *
 * 抽成端口是为了让 ViewModel 可 JVM 单测：`BiometricManager` 是 Android API，
 * 在本地单测里无法构造。生产绑定见 `di/LockModule.kt`。
 */
fun interface BiometricCapability {

    /** 可完成认证返回 true；未设置指纹/面容且无锁屏密码时为 false。 */
    fun canAuthenticate(): Boolean
}

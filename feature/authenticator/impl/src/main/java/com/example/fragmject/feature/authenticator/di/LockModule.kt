package com.example.fragmject.feature.authenticator.di

import android.content.Context
import androidx.biometric.BiometricManager
import com.example.fragmject.feature.authenticator.lock.AuthenticatorLockScope
import com.example.fragmject.feature.authenticator.lock.BiometricCapability
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

/**
 * 生物识别锁的平台侧绑定。
 *
 * 能力判定用 `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`：
 * - 弱生物识别（含部分人脸）也接受，应用锁不需要 Class 3；
 * - 没有生物识别但设了 PIN/图案/密码时仍可开启（退化为设备凭据验证），
 *   否则这类设备会被永久挡在验证器之外。
 */
@Module
@InstallIn(SingletonComponent::class)
object LockModule {

    /**
     * 锁会话的进程级 scope：只用于「退后台 N 秒后自动锁定」的延时任务。
     *
     * 用 `Dispatchers.Main.immediate`：会话状态只在主线程读写，延时任务也回到主线程执行，
     * 不引入额外的线程可见性问题。
     */
    @Provides
    @Singleton
    @AuthenticatorLockScope
    fun provideLockScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Provides
    @Singleton
    fun provideBiometricCapability(
        @ApplicationContext context: Context,
    ): BiometricCapability = BiometricCapability {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }
}

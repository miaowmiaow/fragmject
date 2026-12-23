package com.miaowmiaow.security

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.util.Log

/**
 * 安全库自举入口：只负责加载 native，不做任何业务决策。
 *
 * ## 为什么需要它
 *
 * native 签名守护在 `JNI_OnLoad` 中启动，但 so 的加载此前完全由宿主的
 * [SecurityGuard.install] 驱动。apktool 删掉 `attachBaseContext` 里那一行调用，
 * 就能让签名校验、CRC、maps、守护线程全部不存在，而应用仍能正常启动。
 *
 * 系统会在 `Application.onCreate` 之后、任何业务代码之前创建 ContentProvider；
 * 这里加载 so，即可让 native 守护不再依赖 Java 侧入口。
 *
 * ## 变体差异
 *
 * 是否自动启动守护由 native 编译开关 `SEC_AUTO_GUARD` 决定（见 `security/build.gradle.kts`）：
 * - release：`ON`，so 加载即启动签名守护；
 * - debug：`OFF`，只注册 JNI，保持可调试。
 *
 * ## 关闭方式
 *
 * 若宿主已自行保证 [SecurityGuard.install] 一定被调用，可在 manifest 中用
 * `tools:node="remove"` 移除本 Provider；移除后 native 守护重新回到「删掉 install 即失效」的状态。
 */
class SecurityInitProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        val appContext = context?.applicationContext ?: return true
        return try {
            val info = appContext.applicationInfo
            // 复用 SecurityNative：它包含 DEX 壳场景下的 nativeLibraryDir / APK 内路径兜底。
            // 正常安装时 System.loadLibrary 会直接命中；壳场景走 loadByPath。
            SecurityNative(
                nativeLibraryDir = info?.nativeLibraryDir,
                apkPath = info?.sourceDir,
            ).load()
            true
        } catch (t: Throwable) {
            // 不抛异常：ABI 缺失等情况下由 SecurityGuard.requireNative 的阻断语义兜底，
            // 不应让进程在 Provider 初始化阶段直接崩溃。release 会裁剪 v/d/i/w，这里用 Log.e。
            Log.e(SecurityGuard.TAG, "security auto-init failed", t)
            true
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}

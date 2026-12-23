package com.miaowmiaow.core.webview.ui

import android.content.Context
import android.content.Intent
import android.util.Log
import android.webkit.PermissionRequest
import androidx.core.net.toUri
import com.miaowmiaow.core.android.platform.log.LogSanitizer

/**
 * 网页媒体采集权限（摄像头 / 麦克风）一律拒绝：
 * 本应用只展示图文网页，不存在需要网页调用摄像头或麦克风的功能，也不声明 RECORD_AUDIO。
 * 拒绝时捕获异常：失效请求可能已被系统回收，不能因应答失败影响页面加载。
 */
internal fun PermissionRequest.answerDeny() {
    try {
        deny()
    } catch (e: Exception) {
        Log.w("WebView", "deny permission failed", e)
    }
}


private val ALLOWED_DOWNLOAD_SCHEMES = setOf("http", "https")

internal fun handleDownload(context: Context, url: String) {
    val uri = url.toUri()
    // URL 来自页面的 DownloadListener，可能是 file:// / content:// / 自定义 scheme；
    // 直接 ACTION_VIEW 会把本地文件或应用私有内容交给外部 App，故只放行 http(s)。
    if (uri.scheme?.lowercase() !in ALLOWED_DOWNLOAD_SCHEMES) {
        Log.w("WebView", "拒绝非 http(s) 下载 URL：${LogSanitizer.url(url)}")
        return
    }
    try {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            // 回调不一定发生在 Activity 上下文，显式 NEW_TASK 避免抛异常
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (e: android.content.ActivityNotFoundException) {
        Log.e("WebView", "无应用可处理下载链接：${LogSanitizer.url(url)}", e)
    } catch (e: Exception) {
        Log.e("WebView", "setOnDownloadListener: open url failed: ${LogSanitizer.url(url)}", e)
    }
}

/**
 * 通用 WebView 控制：reload / evaluateJavascript / 加载进度。
 *
 * 不含任何业务语义；文章调试脚本开关等由业务层自行管理。
 */

package com.miaowmiaow.app.devtools

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup.LayoutParams
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.miaowmiaow.core.diagnostics.crash.CrashBootstrap

/**
 * 仅 debug 变体存在的崩溃验证探针。
 *
 * 用途：在真机/模拟器上触发真实 Java 崩溃，验证本地落盘、脱敏、关闭即删除与重启后的退出信息去重。
 * 通过 adb 驱动（`--es action crash|background_crash|disable|enable|clear`）或页面按钮操作；
 * 不进入 release 包，也不参与正常业务入口。
 */
class CrashProbeActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when (intent.getStringExtra(EXTRA_ACTION)) {
            ACTION_CRASH -> crashOnMainThread(delayMillis = 300L)
            ACTION_BACKGROUND_CRASH -> crashOnBackgroundThread()
            ACTION_DISABLE -> applyCapture(enabled = false)
            ACTION_ENABLE -> applyCapture(enabled = true)
            ACTION_CLEAR -> {
                val ok = CrashBootstrap.installedOrNull()?.clearAll()
                Log.i(TAG, "clearAll=$ok")
                finish()
            }
            else -> showUi()
        }
    }

    private fun showUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(MATCH_PARENT, MATCH_PARENT)
            setPadding(48, 96, 48, 48)
        }
        root.addView(TextView(this).apply {
            text = "崩溃诊断探针（仅 debug）\n当前引擎：${CrashBootstrap.installedOrNull() != null}"
        })
        root.addView(button("触发主线程 Java 崩溃（含脱敏样例）") { crashOnMainThread(0L) })
        root.addView(button("触发后台线程 Java 崩溃") { crashOnBackgroundThread() })
        root.addView(button("关闭本地捕获（应删除已有日志）") { applyCapture(false) })
        root.addView(button("开启本地捕获") { applyCapture(true) })
        root.addView(button("清除全部本地日志") {
            CrashBootstrap.installedOrNull()?.clearAll()
            finish()
        })
        setContentView(root)
    }

    private fun button(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        layoutParams = LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        setOnClickListener { onClick() }
    }

    private fun applyCapture(enabled: Boolean) {
        val ok = CrashBootstrap.installedOrNull()?.setCaptureEnabled(enabled)
        Log.i(TAG, "setCaptureEnabled($enabled)=$ok")
        finish()
    }

    private fun crashOnMainThread(delayMillis: Long) {
        window.decorView.postDelayed({ throw probeException("main") }, delayMillis)
    }

    private fun crashOnBackgroundThread() {
        Thread({ throw probeException("background") }, "crash-probe-bg").start()
        window.decorView.postDelayed({ finish() }, 2_000L)
    }

    private fun probeException(threadLabel: String): IllegalStateException {
        // 合成样例（不是真实凭据）：用于确认 URL query/凭据/路径/邮箱在落盘前被脱敏。
        val message = "CrashProbe[$threadLabel] token=probe-secret " +
            "https://example.com/path?token=secret123&x-signature=sig " +
            "password=hunter2 path=/data/user/0/com.miaowmiaow.fragment.project/files/probe.txt " +
            "email=alice@example.com phone=13800138000"
        return IllegalStateException(message)
    }

    private companion object {
        const val TAG = "CrashProbe"
        const val EXTRA_ACTION = "action"
        const val ACTION_CRASH = "crash"
        const val ACTION_BACKGROUND_CRASH = "background_crash"
        const val ACTION_DISABLE = "disable"
        const val ACTION_ENABLE = "enable"
        const val ACTION_CLEAR = "clear"
    }
}

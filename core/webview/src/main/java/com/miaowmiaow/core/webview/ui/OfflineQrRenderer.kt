package com.miaowmiaow.core.webview.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.IOException
import org.json.JSONObject

private const val QR_DOCUMENT = "html/authenticator_qrcode.html"
private const val QR_SCRIPT = "html/qrcode.min.js"
private const val SCRIPT_MARKER = "<!-- OFFLINE_QR_SCRIPT -->"
private const val RENDER_TIMEOUT_MS = 10_000L
private const val TAG = "OfflineQrRenderer"

/** 固定 APK 文档专用；一个可见 entry 的一批数据独占一个新实例，不接通用池或缓存。 */
@Composable
fun OfflineQrRenderer(
    payload: String,
    canRender: () -> Boolean,
    protectWindow: () -> AutoCloseable?,
    loading: @Composable () -> Unit,
    failed: @Composable (retry: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestPermission by rememberUpdatedState(canRender)
    var retry by remember(payload) { mutableIntStateOf(0) }
    key(payload, lifecycle, retry, protectWindow) {
        val slot = remember { OfflineQrSlot(lifecycle, payload, { latestPermission() }, protectWindow) }
        DisposableEffect(slot) {
            lifecycle.addObserver(slot)
            onDispose {
                lifecycle.removeObserver(slot)
                slot.release()
            }
        }
        Box(modifier, contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { FrameLayout(it).apply { isSaveFromParentEnabled = false } },
                modifier = Modifier.fillMaxSize(),
                update = { slot.update(it) },
                onRelease = { slot.release() },
            )
            when (slot.phase) {
                RenderPhase.Loading -> loading()
                RenderPhase.Failed -> failed { retry++ }
                RenderPhase.Ready -> Unit
            }
        }
    }
}

private enum class RenderPhase { Loading, Ready, Failed }

/** 只在主线程访问；隐藏/作废同步于生命周期事件，而不是等下一帧的重组。 */
private class OfflineQrSlot(
    private val lifecycle: Lifecycle,
    private val payload: String,
    private val canRender: () -> Boolean,
    private val protectWindow: () -> AutoCloseable?,
) : LifecycleEventObserver {
    var phase by mutableStateOf(RenderPhase.Loading)
        private set

    private var foregroundGeneration by mutableIntStateOf(0)
    private var startedGeneration = 0
    private var attempt: OfflineQrAttempt? = null
    private var released = false

    fun update(host: FrameLayout) {
        val generation = foregroundGeneration
        if (!isAllowed()) {
            withdraw()
            return
        }
        if (startedGeneration == generation) return
        startedGeneration = generation
        val protection = try {
            protectWindow()
        } catch (failure: RuntimeException) {
            logFailure("window protection", failure)
            null
        }
        if (protection == null) {
            phase = RenderPhase.Failed
            return
        }
        val next = try {
            OfflineQrAttempt(host, protection, ::mayContinue, ::onReady, ::onFailure)
        } catch (failure: RuntimeException) {
            logFailure("create", failure)
            cleanupStep("window release", protection::close)
            phase = RenderPhase.Failed
            return
        }
        attempt = next
        next.start(payload)
    }

    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_RESUME -> foregroundGeneration++
            Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> withdraw()
            else -> Unit
        }
    }

    fun release() {
        released = true
        withdraw()
    }

    private fun isAllowed(): Boolean = !released && lifecycle.currentState == Lifecycle.State.RESUMED && canRender()

    private fun mayContinue(candidate: OfflineQrAttempt): Boolean {
        if (attempt !== candidate) return false
        if (isAllowed()) return true
        withdraw()
        return false
    }

    private fun onReady(candidate: OfflineQrAttempt) {
        if (mayContinue(candidate)) {
            candidate.reveal()
            phase = RenderPhase.Ready
        }
    }

    private fun onFailure(candidate: OfflineQrAttempt, rendererGone: Boolean) {
        if (attempt !== candidate) return
        attempt = null
        candidate.destroy(rendererGone)
        phase = if (isAllowed()) RenderPhase.Failed else RenderPhase.Loading
    }

    private fun withdraw() {
        val previous = attempt
        attempt = null
        previous?.destroy()
        phase = RenderPhase.Loading
    }
}

private class OfflineQrAttempt(
    private val host: FrameLayout,
    private val protection: AutoCloseable,
    private val mayContinue: (OfflineQrAttempt) -> Boolean,
    private val onReady: (OfflineQrAttempt) -> Unit,
    private val onFailure: (OfflineQrAttempt, Boolean) -> Unit,
) {
    private val view = createOfflineWebView(host)
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { onFailure(this, false) }
    private var pendingAttachment: View.OnAttachStateChangeListener? = null
    private var renderClient: OfflineQrClient? = null
    private var visualReady = false

    fun start(payload: String) {
        guardWebView("load document") {
            val assets = host.context.assets
            val document = assets.open(QR_DOCUMENT).bufferedReader().use { it.readText() }
            val script = assets.open(QR_SCRIPT).bufferedReader().use { it.readText() }
            check(SCRIPT_MARKER in document)
            val html = document.replace(SCRIPT_MARKER, "<script>$script</script>")
            val client = OfflineQrClient(this, payload)
            renderClient = client
            view.webViewClient = client
            val match = ViewGroup.LayoutParams.MATCH_PARENT
            host.addView(view, FrameLayout.LayoutParams(match, match))
            handler.postDelayed(timeout, RENDER_TIMEOUT_MS)
            view.loadDataWithBaseURL("about:blank", html, "text/html", "UTF-8", null)
        }
    }

    fun render(payload: String) {
        if (!mayContinue(this)) return
        // 载荷只作为 JSON 字符串传递，不拼进 HTML；兼容旧版 Chromium 的 JS 字符串语法。
        val argument = JSONObject.quote(payload).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
        guardWebView("render document") {
            view.evaluateJavascript("renderQr(JSON.parse($argument))") { result ->
                if (!mayContinue(this)) return@evaluateJavascript
                if (result == "true") waitForVisualState() else failed()
            }
        }
    }

    private fun waitForVisualState() {
        // INVISIBLE 的 WebView 必须已附着，并在视觉回调中变为 VISIBLE，首帧才有绘制保证。
        if (view.isAttachedToWindow) {
            postVisualState()
            return
        }
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                view.removeOnAttachStateChangeListener(this)
                pendingAttachment = null
                postVisualState()
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        pendingAttachment = listener
        view.addOnAttachStateChangeListener(listener)
    }

    private fun postVisualState() {
        if (!mayContinue(this)) return
        guardWebView("wait for visual state") {
            view.postVisualStateCallback(0L, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (!visualReady) {
                        visualReady = true
                        onReady(this@OfflineQrAttempt)
                    }
                }
            })
        }
    }

    private inline fun guardWebView(stage: String, action: () -> Unit) {
        try {
            action()
        } catch (failure: IOException) {
            logFailure(stage, failure)
            failed()
        } catch (failure: RuntimeException) {
            logFailure(stage, failure)
            failed()
        }
    }

    fun reveal() {
        handler.removeCallbacks(timeout)
        view.visibility = View.VISIBLE
    }

    fun failed(rendererGone: Boolean = false) = onFailure(this, rendererGone)

    fun destroy(rendererGone: Boolean = false) {
        try {
            renderClient?.invalidate()
            renderClient = null
            cleanupStep("hide renderer") { view.visibility = View.INVISIBLE }
            handler.removeCallbacks(timeout)
            pendingAttachment?.let { listener ->
                cleanupStep("clear attachment callback") { view.removeOnAttachStateChangeListener(listener) }
            }
            pendingAttachment = null
            if (!rendererGone) cleanupStep("stop renderer", view::stopLoading)
            cleanupStep("detach renderer") { host.removeView(view) }
            cleanupStep("destroy renderer", view::destroy)
        } finally {
            cleanupStep("window release", protection::close)
        }
    }
}

private class OfflineQrClient(attempt: OfflineQrAttempt, private var payload: String?) : WebViewClient() {
    private var active: OfflineQrAttempt? = attempt

    fun invalidate() {
        active = null
        payload = null
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
        WebResourceResponse("text/plain", "UTF-8", null)

    override fun onPageFinished(view: WebView, url: String) {
        val current = payload ?: return
        payload = null
        active?.render(current)
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) active?.failed()
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        active?.failed(rendererGone = true)
        return true
    }
}

private inline fun cleanupStep(stage: String, action: () -> Unit) {
    try {
        action()
    } catch (failure: RuntimeException) {
        logFailure(stage, failure)
    }
}

/** WebView 异常的正文可能包含页面数据，只打印固定阶段和异常类型。 */
private fun logFailure(stage: String, failure: Exception) {
    Log.w(TAG, "$stage failed (${failure.javaClass.simpleName})")
}

@SuppressLint("SetJavaScriptEnabled") // 仅固定 APK HTML 的本地二维码编码需要 JS。
@Suppress("DEPRECATION") // 明确关闭旧版 WebView 的 file URL 访问能力。
private fun createOfflineWebView(host: FrameLayout): WebView = WebView(host.context).apply {
    visibility = View.INVISIBLE
    isSaveEnabled = false
    isSaveFromParentEnabled = false
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    settings.apply {
        javaScriptEnabled = true
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        blockNetworkLoads = true
        allowFileAccess = false
        allowContentAccess = false
        allowFileAccessFromFileURLs = false
        allowUniversalAccessFromFileURLs = false
        domStorageEnabled = false
        cacheMode = WebSettings.LOAD_NO_CACHE
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    }
    setOnLongClickListener { true }
    isLongClickable = false
}

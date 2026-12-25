package com.miaowmiaow.core.webview.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.miaowmiaow.core.android.platform.app.AppCoroutineScope
import com.miaowmiaow.core.webview.cache.WebCacheFiles
import com.miaowmiaow.core.webview.cache.WebCacheGenerations
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** SharedPreferences 上下文只负责持久化；同步缓存闸门不等待磁盘保存或删除。 */
@Singleton
internal class SharedPreferencesWebCacheSettings internal constructor(
    private val prefs: SharedPreferences,
    private val appScope: CoroutineScope,
    private val files: WebCacheFiles,
) : WebCacheSettings {

    @Inject
    constructor(@ApplicationContext context: Context, appScope: AppCoroutineScope, files: WebCacheFiles) :
        this(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE), appScope, files)

    // 读取并打开流、缓存提交、设置变更和会话换代共用这个闸门。
    internal val gate = Any()
    private val saveMutex = Mutex()
    private val sweepMutex = Mutex()
    private var session = 0L
    private var pendingSessionCleanups = 0
    private val availableSession = MutableStateFlow<Long?>(session)
    private var desired = CacheState(
        web = prefs.getBoolean(KEY_WEB, true),
        credentialed = prefs.getBoolean(KEY_CREDENTIALED, true),
        privatePage = prefs.getBoolean(KEY_PRIVATE_PAGE, false),
        generations = WebCacheGenerations(
            anonymous = WebCacheGenerations.stored(prefs.getString(KEY_ANONYMOUS_GEN, null)),
            credentialed = WebCacheGenerations.stored(prefs.getString(KEY_CREDENTIALED_GEN, null)),
            html = WebCacheGenerations.stored(prefs.getString(KEY_HTML_GEN, null)),
        ),
    )
    private var confirmed = desired
    private val _saveState = MutableStateFlow(WebCacheSaveState.SAVED)
    override val saveState = _saveState.asStateFlow()
    private val _webCacheEnabled = MutableStateFlow(desired.web)
    override val webCacheEnabled = _webCacheEnabled.asStateFlow()
    private val _credentialedCachingEnabled = MutableStateFlow(desired.credentialed)
    override val credentialedCachingEnabled = _credentialedCachingEnabled.asStateFlow()
    private val _privatePageCachingEnabled = MutableStateFlow(desired.privatePage)
    override val privatePageCachingEnabled = _privatePageCachingEnabled.asStateFlow()
    private val _credentialedNotice = MutableStateFlow(false)
    override val credentialedNotice = _credentialedNotice.asStateFlow()

    init {
        requestSweep()
    }

    override fun setWebCacheEnabled(enabled: Boolean) = change {
        if (web && !enabled) copy(web = false, generations = generations.retireAll()) else copy(web = enabled)
    }

    override fun setCredentialedCachingEnabled(enabled: Boolean) = change {
        if (credentialed && !enabled) copy(credentialed = false, generations = generations.retireCredentialed())
        else copy(credentialed = enabled)
    }

    override fun setPrivatePageCachingEnabled(enabled: Boolean) = change { copy(privatePage = enabled) }
    override fun retrySave() = change { this }

    private fun change(transform: CacheState.() -> CacheState) {
        val retired = synchronized(gate) {
            val next = desired.transform()
            if (next == desired && _saveState.value != WebCacheSaveState.FAILED) return
            val retired = next.generations != desired.generations
            if (retired) _credentialedNotice.value = false
            desired = next
            publishSwitches()
            _saveState.value = WebCacheSaveState.SAVING
            retired
        }
        appScope.launch { persist() }
        if (retired) requestSweep()
    }

    fun beginSessionCleanup() = synchronized(gate) {
        session++
        pendingSessionCleanups++
        availableSession.value = null
    }

    fun finishSessionCleanup() = synchronized(gate) {
        pendingSessionCleanups--
        if (pendingSessionCleanups == 0) availableSession.value = session
    }

    fun borrowSession(): Long? = synchronized(gate) { availableSession.value }

    suspend fun awaitSession(): Long = availableSession.filterNotNull().first()

    fun retireAll() = synchronized(gate) {
        desired = desired.copy(generations = desired.generations.retireAll())
        _credentialedNotice.value = false
        _saveState.value = WebCacheSaveState.SAVING
    }

    /** 外部调用方将在闸门内把快照与打开流/提交文件串在一起。 */
    fun snapshot(): WebCacheSnapshot = synchronized(gate) {
        WebCacheSnapshot(
            session = session,
            generations = desired.generations,
            web = desired.web && confirmed.web &&
                desired.generations.anonymous == confirmed.generations.anonymous,
            credentialed = desired.credentialed && confirmed.credentialed &&
                desired.generations.credentialed == confirmed.generations.credentialed,
            privatePage = desired.privatePage && confirmed.privatePage,
        )
    }

    /** UI 展示目标值与保存状态；真正准入只看 snapshot。 */
    private fun publishSwitches() {
        _webCacheEnabled.value = desired.web
        _credentialedCachingEnabled.value = desired.credentialed
        _privatePageCachingEnabled.value = desired.privatePage
    }

    @SuppressLint("UseKtx", "ApplySharedPref") // 后台持久化必须读取 commit 的结果，失败时保留重试状态。
    suspend fun persist(): Boolean = saveMutex.withLock {
        val state = synchronized(gate) {
            if (_saveState.value == WebCacheSaveState.SAVED) return@withLock true
            desired
        }
        val saved = try {
            prefs.edit()
                .putBoolean(KEY_WEB, state.web)
                .putBoolean(KEY_CREDENTIALED, state.credentialed)
                .putBoolean(KEY_PRIVATE_PAGE, state.privatePage)
                .putString(KEY_ANONYMOUS_GEN, state.generations.anonymous)
                .putString(KEY_CREDENTIALED_GEN, state.generations.credentialed)
                .putString(KEY_HTML_GEN, state.generations.html)
                // commit 失败仍会更新 prefs 内存副本；同值重试必须产生真正的磁盘写入。
                .putString(KEY_WRITE_ID, UUID.randomUUID().toString())
                .commit()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not save WebView cache settings", e)
            false
        }
        synchronized(gate) {
            if (saved) confirmed = state
            if (state == desired) {
                _saveState.value = if (saved) WebCacheSaveState.SAVED else WebCacheSaveState.FAILED
            }
        }
        saved
    }

    /** 只扫描/删除确定不会再成为当前代的目录；同一进程中串行清扫。 */
    suspend fun sweep() = sweepMutex.withLock {
        files.sweep { file -> synchronized(gate) { files.isCurrent(file, desired.generations) } }
    }

    private fun requestSweep() {
        appScope.launch {
            try {
                sweep()
            } catch (e: IOException) {
                Log.w(TAG, "Could not remove retired WebView cache entries", e)
            }
        }
    }

    override fun consumeCredentialedNotice() = synchronized(gate) { _credentialedNotice.value = false }

    override fun notifyCredentialedCacheUsed() = synchronized(gate) {
        val state = snapshot()
        if (state.web && state.credentialed) _credentialedNotice.value = true
    }

    private data class CacheState(
        val web: Boolean,
        val credentialed: Boolean,
        val privatePage: Boolean,
        val generations: WebCacheGenerations,
    )

    private companion object {
        const val TAG = "WebCacheSettings"
        const val PREFS_NAME = "web_cache_settings"
        const val KEY_WEB = "web_cache_enabled"
        const val KEY_CREDENTIALED = "credentialed_caching_enabled"
        const val KEY_PRIVATE_PAGE = "private_page_caching_enabled"
        const val KEY_ANONYMOUS_GEN = "anonymous_generation"
        const val KEY_CREDENTIALED_GEN = "credentialed_generation"
        const val KEY_HTML_GEN = "html_generation"
        const val KEY_WRITE_ID = "write_id"
    }
}

internal data class WebCacheSnapshot(
    val session: Long,
    val generations: WebCacheGenerations,
    val web: Boolean,
    val credentialed: Boolean,
    val privatePage: Boolean,
)

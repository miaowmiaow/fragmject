package com.miaowmiaow.feature.picture.state

import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import com.miaowmiaow.core.domain.repository.AlbumRepository
import com.miaowmiaow.core.domain.repository.MediaRepository
import com.miaowmiaow.core.domain.repository.PictureSelectionRepository
import com.miaowmiaow.core.domain.repository.PictureSelectionRepository.CaptureDisposition
import com.miaowmiaow.core.domain.repository.PictureSelectionRepository.PendingCapture
import com.miaowmiaow.feature.picture.model.Album
import com.miaowmiaow.feature.picture.model.MediaItem
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val PICTURE_FLOW_TAG = "PictureFlowState"

/** 等待拍照结果的记录超过该时长视为陈旧（结果不会再回调），允许自动清理后重新拍照。 */
private const val STALE_CAPTURE_THRESHOLD_MS = 10 * 60 * 1000L

/**
 * 图片选择/预览/编辑流程共享状态（进程级单例）。
 *
 * 降级自 navigation-runtime 的通用流程作用域机制（NavFlowScope 三件套）：项目仅 picture
 * 一个流程，通用抽象属过度设计，故收敛为 Hilt @Singleton 由 picture 内部持有。跨流程的
 * 状态残留由 [reset] 在进入选择器时归零；相册查询与分页由 [AlbumPagingState]
 * 持有独立版本号，重复查询会取消上一次结果。
 */
@Singleton
class PictureFlowState @Inject constructor(
    private val mediaRepository: MediaRepository,
    // 只用于构造 paging，本类不再持有引用。
    albumRepository: AlbumRepository,
    private val editedUriResolver: EditedUriResolver,
    private val selectionRepository: PictureSelectionRepository,
) {

    private val flowScope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, e ->
                // fire-and-forget 的 KV 写入失败不能从 Main scope 逃逸成进程崩溃。
                Log.e(PICTURE_FLOW_TAG, "picture flow scope failed", e)
            },
    )

    private val paging = AlbumPagingState(albumRepository, flowScope)

    val albumResult: StateFlow<List<Album>> = paging.albumResult
    val currAlbumResult: StateFlow<List<MediaItem>> = paging.currAlbumResult
    val currAlbumId: StateFlow<String> = paging.currAlbumId
    val currAlbumName: StateFlow<String> = paging.currAlbumName
    val hasMore: StateFlow<Boolean> = paging.hasMore
    val isLoadingMore: StateFlow<Boolean> = paging.isLoadingMore
    val loadMoreError: StateFlow<Boolean> = paging.loadMoreError
    val queryAttempted: StateFlow<Boolean> = paging.queryAttempted
    val queryError: StateFlow<Boolean> = paging.queryError

    private val _selectedUris = MutableStateFlow<List<String>>(emptyList())
    val selectedUris: StateFlow<List<String>> = _selectedUris.asStateFlow()
    private val _selectedUriSet = MutableStateFlow<Set<String>>(emptySet())
    val selectedUriSet: StateFlow<Set<String>> = _selectedUriSet.asStateFlow()

    private val _albumMenuExpanded = MutableStateFlow(false)
    val albumMenuExpanded: StateFlow<Boolean> = _albumMenuExpanded.asStateFlow()
    private val _hasPermission = MutableStateFlow(false)
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()
    private val _takePictureUri = MutableStateFlow<Uri?>(null)
    val takePictureUri: StateFlow<Uri?> = _takePictureUri.asStateFlow()
    private var inMemoryCaptureDisposition: CaptureDisposition? = null
    private val takePictureMutex = Mutex()

    /** 预览快照：进入预览时由 [startPreview] 一次性解析，预览页只读此快照，不随相册切换漂移。 */
    private val _previewSource = MutableStateFlow<List<MediaItem>>(emptyList())
    val previewSource: StateFlow<List<MediaItem>> = _previewSource.asStateFlow()

    fun toggleSelection(uri: String, maxSelection: Int = 9) {
        if (uri in _selectedUriSet.value) {
            _selectedUris.value -= uri
            _selectedUriSet.value -= uri
        } else if (_selectedUris.value.size < maxSelection) {
            _selectedUris.value += uri
            _selectedUriSet.value += uri
        } else {
            return
        }
        persistSelection()
    }

    /**
     * 从持久记录恢复选中态。
     *
     * 只在内存为空时生效：进程内返回/再次进入时内存里已经是更新的状态，不能覆盖。
     * 调用点见 `PicturePreviewNavKey` 的渲染（返回栈重建）与选择器的
     * `SelectorPermissionEffect`（重建后回到选择器）。
     */
    suspend fun restorePersistedSelection() {
        if (_selectedUris.value.isNotEmpty()) return
        val persisted = selectionRepository.loadSelectedUris()
        if (persisted.isEmpty()) return
        _selectedUris.value = persisted
        _selectedUriSet.value = persisted.toSet()
    }

    /**
     * 选中态落库。
     *
     * 选中列表是纯 UI 状态，但预览页返回栈在进程重建后会恢复：不落库就会退回「未选中」，
     * 预览底部按钮从「取消选择」变回「选择」、缩略图条没有勾选标记，
     * 且「完成」会把空列表报给调用方。
     */
    private fun persistSelection() {
        val snapshot = _selectedUris.value
        flowScope.launch { selectionRepository.saveSelectedUris(snapshot) }
    }

    fun setAlbumMenuExpanded(expanded: Boolean) {
        _albumMenuExpanded.value = expanded
    }

    fun setHasPermission(granted: Boolean) {
        _hasPermission.value = granted
    }

    suspend fun createTakePictureUri(): Uri? = takePictureMutex.withLock {
        // 当前进程正在等待拍照结果时不能覆盖 URI。
        val inMemoryUri = _takePictureUri.value
        if (inMemoryUri != null) {
            val persisted = selectionRepository.loadPendingCapture()
            if (persisted?.uri == inMemoryUri.toString()) {
                val disposition = inMemoryCaptureDisposition ?: persisted.disposition
                if (disposition == CaptureDisposition.AWAITING_RESULT) {
                    if (!isStaleAwaitingCapture(persisted)) return@withLock null
                    // 超过阈值仍在等待结果：清掉陈旧记录与预创建 Uri，继续新建
                    if (deleteCapture(persisted.uri)) {
                        selectionRepository.savePendingCapture(null)
                    }
                    _takePictureUri.value = null
                    inMemoryCaptureDisposition = null
                } else {
                    if (!recoverPersistedCapture()) return@withLock null
                    _takePictureUri.value = null
                    inMemoryCaptureDisposition = null
                }
            } else {
                // 写入持久状态失败且清理也失败时，保留内存引用并在下一次尝试重试删除。
                if (!deleteCapture(inMemoryUri.toString())) return@withLock null
                _takePictureUri.value = null
                inMemoryCaptureDisposition = null
            }
        }
        // 重建后遗留的结果/取消记录先幂等恢复或清理；仍在等待 Activity Result 时不覆盖 URI。
        if (!recoverPersistedCapture()) return@withLock null

        val uriString = mediaRepository.createImageUri()
        if (uriString.isEmpty()) return@withLock null
        val uri = uriString.toUri()
        if (!selectionRepository.savePendingCapture(
                PendingCapture(uriString, CaptureDisposition.AWAITING_RESULT, System.currentTimeMillis()),
            )
        ) {
            _takePictureUri.value = uri
            inMemoryCaptureDisposition = CaptureDisposition.DELETE
            if (deleteCapture(uriString)) {
                _takePictureUri.value = null
                inMemoryCaptureDisposition = null
            } else {
                Log.e("PictureFlowState", "Unable to persist or clean pending capture URI: $uri")
            }
            return@withLock null
        }
        _takePictureUri.value = uri
        inMemoryCaptureDisposition = CaptureDisposition.AWAITING_RESULT
        uri
    }

    private suspend fun recoverPersistedCapture(): Boolean {
        val persisted = selectionRepository.loadPendingCapture() ?: return true
        val capture = resolveCaptureIntent(persisted)
        return if (capture.disposition == CaptureDisposition.AWAITING_RESULT) {
            recoverAwaitingCapture(capture)
        } else {
            recoverFinishedCapture(capture)
        }
    }

    private fun resolveCaptureIntent(persisted: PendingCapture): PendingCapture =
        if (_takePictureUri.value?.toString() == persisted.uri) {
            inMemoryCaptureDisposition?.let { persisted.copy(disposition = it) } ?: persisted
        } else {
            persisted
        }

    /** 陈旧的等待结果记录会永久阻塞拍照：删除预创建 Uri 与记录后允许重新拍照。 */
    private suspend fun recoverAwaitingCapture(capture: PendingCapture): Boolean {
        if (!isStaleAwaitingCapture(capture)) return false
        if (!deleteCapture(capture.uri)) return false
        if (!selectionRepository.savePendingCapture(null)) {
            Log.e("PictureFlowState", "Unable to clear stale awaiting capture record: ${capture.uri.toUri()}")
            return false
        }
        clearInMemoryCapture(capture.uri)
        return true
    }

    /** PUBLISH 记录尝试补发布，失败或 DELETE 记录则删除；全部成功后清记录。 */
    private suspend fun recoverFinishedCapture(capture: PendingCapture): Boolean {
        val uri = capture.uri.toUri()
        val published = capture.disposition == CaptureDisposition.PUBLISH && try {
            mediaRepository.finishImageUri(capture.uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("PictureFlowState", "Unable to recover pending capture by publishing: $uri", e)
            false
        }
        val resolved = published || deleteCapture(capture.uri)
        if (!resolved) return false
        if (!selectionRepository.savePendingCapture(null)) {
            Log.e("PictureFlowState", "Unable to clear recovered capture URI: $uri")
            return false
        }
        clearInMemoryCapture(capture.uri)
        return true
    }

    private fun clearInMemoryCapture(uri: String) {
        if (_takePictureUri.value?.toString() == uri) {
            _takePictureUri.value = null
            inMemoryCaptureDisposition = null
        }
    }

    private fun isStaleAwaitingCapture(capture: PendingCapture): Boolean {
        // 缺省 createdAt（旧数据）或超过阈值视为陈旧（结果不再回调）
        return capture.createdAt <= 0L || System.currentTimeMillis() - capture.createdAt > STALE_CAPTURE_THRESHOLD_MS
    }

    /**
     * 拍照成功：先从内存或持久记录恢复 URI，再清除 pending 状态。
     * 发布失败时尝试删除；删除失败则保留持久 URI，以便后续重试清理。
     */
    suspend fun finishTakePictureUri(): Boolean = takePictureMutex.withLock {
        val uri = pendingCaptureUri() ?: return@withLock false
        inMemoryCaptureDisposition = CaptureDisposition.PUBLISH
        val savedResult = selectionRepository.savePendingCapture(
            PendingCapture(
                uri.toString(),
                CaptureDisposition.PUBLISH,
                pendingCaptureCreatedAt(uri),
            ),
        )
        if (!savedResult) {
            // 仍尝试发布；当前进程保留 PUBLISH 意图，供持久状态写入失败后的重试使用。
            Log.e("PictureFlowState", "Unable to persist capture result before publishing: $uri")
        }
        val published = try {
            mediaRepository.finishImageUri(uri.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("PictureFlowState", "finishTakePictureUri failed: $uri", e)
            false
        }
        if (published) {
            clearPendingCapture(uri)
            return@withLock true
        }

        Log.e("PictureFlowState", "finishTakePictureUri failed, deleting pending record: $uri")
        inMemoryCaptureDisposition = CaptureDisposition.DELETE
        selectionRepository.savePendingCapture(
            PendingCapture(uri.toString(), CaptureDisposition.DELETE, pendingCaptureCreatedAt(uri)),
        )
        if (deleteCapture(uri.toString())) {
            clearPendingCapture(uri)
        } else {
            Log.e("PictureFlowState", "Unable to delete pending capture URI; retaining it for retry: $uri")
        }
        false
    }

    private suspend fun pendingCaptureCreatedAt(uri: Uri): Long =
        selectionRepository.loadPendingCapture()
            ?.takeIf { it.uri == uri.toString() }
            ?.createdAt
            ?.takeIf { it > 0L }
            ?: System.currentTimeMillis()

    suspend fun deleteTakePictureUri(): Boolean = takePictureMutex.withLock {
        val uri = pendingCaptureUri() ?: return@withLock true
        inMemoryCaptureDisposition = CaptureDisposition.DELETE
        selectionRepository.savePendingCapture(
            PendingCapture(uri.toString(), CaptureDisposition.DELETE, pendingCaptureCreatedAt(uri)),
        )
        val deleted = deleteCapture(uri.toString())
        if (deleted) {
            clearPendingCapture(uri)
        } else {
            Log.e("PictureFlowState", "Unable to delete pending capture URI; retaining it for retry: $uri")
        }
        deleted
    }

    private suspend fun pendingCaptureUri(): Uri? {
        _takePictureUri.value?.let { return it }
        val capture = selectionRepository.loadPendingCapture() ?: return null
        return capture.uri.takeIf { it.isNotBlank() }?.toUri()?.also {
            _takePictureUri.value = it
            inMemoryCaptureDisposition = capture.disposition
        }
    }

    private suspend fun deleteCapture(uri: String): Boolean = try {
        mediaRepository.deleteImageUri(uri)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("PictureFlowState", "Unable to delete pending capture URI: $uri", e)
        false
    }

    private suspend fun clearPendingCapture(uri: Uri) {
        if (!selectionRepository.savePendingCapture(null)) {
            Log.e("PictureFlowState", "Unable to clear persisted pending capture URI: $uri")
        }
        if (_takePictureUri.value == uri) {
            _takePictureUri.value = null
            inMemoryCaptureDisposition = null
        }
    }

    /**
     * 编辑保存成功后的收尾：只更新当前进程的内存态。
     *
     * 原图保留，且替换关系不再落库：
     * - 同进程返回预览时立即显示编辑图；
     * - 进程重建/返回栈恢复后预览显示原图（原图仍存在，不会出现坏图）；
     * - 其他页面重新打开原图时也显示原图，不会被历史编辑全局覆盖。
     */
    fun applyEditResult(oldUri: Uri, newUri: Uri) {
        updateMediaUri(oldUri, newUri)
    }

    private fun updateMediaUri(oldUri: Uri, newUri: Uri) {
        val oldStr = oldUri.toString()
        val newStr = newUri.toString()
        paging.updateUri(oldUri, newUri)
        _selectedUris.value = _selectedUris.value.map { if (it == oldStr) newStr else it }
        _selectedUriSet.value = _selectedUriSet.value.map { if (it == oldStr) newStr else it }.toSet()
        // 选中项也要跟着换成新 uri，否则重建后勾选标记落在旧图上
        persistSelection()
        // 记录替换关系：预览页若因返回栈重建而再次 startPreview，也能解析到新图
        editedUriResolver.remember(oldStr, newStr)
        // 同步更新预览快照，使编辑保存后返回预览页仍显示新图
        _previewSource.value = _previewSource.value.map { item ->
            if (item.uri.toString() == oldStr) item.clone().apply { uri = newUri } else item
        }
    }

    fun updateCurrAlbum(albumId: String) = paging.updateAlbum(albumId)

    fun loadMore() = paging.loadMore()

    fun retryLoadMore() = paging.retryLoadMore()

    /**
     * 进入预览：按 [uris] 顺序解析出 [MediaItem] 快照，预览页只读此快照。
     *
     * - 命中本地媒体（选图流程）：直接取相册里的 MediaItem，跨相册也能正确命中；
     * - 未命中：按原样回退成一个只带 uri 的 MediaItem——**不要**换成空占位 uri。
     *   预览页不止用于本地相册，信息流的封面是网络 URL，回退成占位会显示一片空白。
     *   只有确实是空串时才用占位，避免 coil 拿到空 model。
     *
     * 解析前先沿替换链把原图 uri 换成编辑后的 uri：返回栈里的 NavKey 始终保留
     * 编辑前的 uri（进程重建后尤其如此），不替换就会继续显示旧图。
     *
     * @param restoreSelection 选图流程态在**返回栈重建**（进程重建）后传 true：先按持久记录
     *   恢复选中态，避免底部按钮与缩略图勾选退回「未选中」。进程内返回时内存里是最新状态，
     *   传 false 不打扰它。
     */
    suspend fun startPreview(uris: List<String>, restoreSelection: Boolean = false) {
        if (restoreSelection) restorePersistedSelection()
        val resolved = ArrayList<MediaItem>(uris.size)
        // 走 uri 索引直查（O(M)），不再 flatten 全量后线性查找
        uris.forEachIndexed { index, rawUri ->
            val uriStr = editedUriResolver.resolve(rawUri)
            resolved += paging.mediaItem(uriStr)
                ?: MediaItem("", uriStr.takeIf { it.isNotBlank() }?.toUri() ?: "empty://preview/$index".toUri())
        }
        _previewSource.value = resolved
    }

    fun queryAlbum() = paging.query(_hasPermission.value)

    /** 进入图片流程时归零跨流程残留状态（等价于原「每次流程新建实例」的语义）。 */
    fun reset() {
        paging.reset()
        _selectedUris.value = emptyList()
        _selectedUriSet.value = emptySet()
        _albumMenuExpanded.value = false
        _hasPermission.value = false
        // 内存里残留的 AWAITING_RESULT 记录不再需要恢复：清记录并按现有删除逻辑清理预创建 Uri
        if (inMemoryCaptureDisposition == CaptureDisposition.AWAITING_RESULT) {
            val pendingUri = _takePictureUri.value
            _takePictureUri.value = null
            inMemoryCaptureDisposition = null
            if (pendingUri != null) {
                flowScope.launch {
                    selectionRepository.savePendingCapture(
                        PendingCapture(
                            pendingUri.toString(),
                            CaptureDisposition.DELETE,
                            System.currentTimeMillis(),
                        ),
                    )
                    if (deleteCapture(pendingUri.toString())) {
                        selectionRepository.savePendingCapture(null)
                    }
                }
            }
        } else {
            _takePictureUri.value = null
            inMemoryCaptureDisposition = null
        }
        _previewSource.value = emptyList()
        // 持久记录一并归零：否则上一次流程的选中态会在下次进程重建时被恢复出来
        flowScope.launch { selectionRepository.saveSelectedUris(emptyList()) }
    }
}

package com.example.fragmject.feature.picture.state

import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import com.example.fragmject.core.domain.repository.AlbumPage
import com.example.fragmject.core.domain.repository.AlbumRepository
import com.example.fragmject.feature.picture.model.Album
import com.example.fragmject.feature.picture.model.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "AlbumPagingState"

/** 选图网格每页大小：4 列 × 50 行，兼顾首屏速度与滚动连续性。 */
private const val PAGE_SIZE = 200

/** 已加载相册的缓存上限；超过后淘汰最久未访问的非当前相册，避免切相册无限占内存。 */
private const val MAX_CACHED_ALBUMS = 4

/**
 * 相册列表与图片分页状态机。
 *
 * 职责边界：
 * - 相册摘要（名称/封面/总数）与当前相册的已加载图片；
 * - 第一页、滚动加载更多、失败重试；
 * - 按 uri 反查 [MediaItem]（预览/编辑替换需要）；
 * - 编辑替换后同步已加载列表与索引。
 *
 * 选中态、拍照、预览快照仍留在 [PictureFlowState]；本类只接收它创建的 [scope]
 * （Main.immediate + CoroutineExceptionHandler）。
 */
internal class AlbumPagingState(
    private val albumRepository: AlbumRepository,
    private val scope: CoroutineScope,
    private val mapDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {

    // 只在 scope（Main.immediate）上访问；见 PictureFlowState 原有说明。
    private val mediaMap = HashMap<String, MutableList<MediaItem>>()
    private val mediaIndex = HashMap<String, MediaItem>()
    private val hasMoreMap = HashMap<String, Boolean>()
    private val albumOrder = ArrayDeque<String>()

    private var queryJob: Job? = null
    private var queryVersion = 0
    private var loadMoreJob: Job? = null
    private var albumLoadVersion = 0
    private var currentAlbumId: String? = null

    private val _albumResult = MutableStateFlow<List<Album>>(emptyList())
    val albumResult: StateFlow<List<Album>> = _albumResult.asStateFlow()
    private val _currAlbumResult = MutableStateFlow<List<MediaItem>>(emptyList())
    val currAlbumResult: StateFlow<List<MediaItem>> = _currAlbumResult.asStateFlow()
    private val _currAlbumId = MutableStateFlow("")
    val currAlbumId: StateFlow<String> = _currAlbumId.asStateFlow()
    private val _currAlbumName = MutableStateFlow("")
    val currAlbumName: StateFlow<String> = _currAlbumName.asStateFlow()
    private val _hasMore = MutableStateFlow(false)
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()
    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()
    private val _loadMoreError = MutableStateFlow(false)
    val loadMoreError: StateFlow<Boolean> = _loadMoreError.asStateFlow()
    private val _queryAttempted = MutableStateFlow(false)
    val queryAttempted: StateFlow<Boolean> = _queryAttempted.asStateFlow()
    private val _queryError = MutableStateFlow(false)
    val queryError: StateFlow<Boolean> = _queryError.asStateFlow()

    /** 查询相册摘要并加载第一个相册的首屏；重复调用会取消上一次查询。 */
    fun query(hasPermission: Boolean) {
        queryJob?.cancel()
        loadMoreJob?.cancel()
        val version = ++queryVersion
        albumLoadVersion++
        _queryError.value = false
        queryJob = scope.launch {
            try {
                val groups = albumRepository.queryAlbums()
                if (version != queryVersion) return@launch
                mediaMap.clear()
                mediaIndex.clear()
                hasMoreMap.clear()
                albumOrder.clear()
                _hasMore.value = false
                _isLoadingMore.value = false
                _loadMoreError.value = false

                val albums = groups.map { group ->
                    Album(
                        id = group.id,
                        name = group.name,
                        uri = group.coverUri.toUri(),
                        size = group.count.toString(),
                    )
                }
                _albumResult.value = albums
                val totalCount = groups.sumOf { it.count }
                if (totalCount == 0 && !hasPermission) {
                    _albumResult.value = emptyList()
                    clearCurrentAlbum()
                    return@launch
                }
                val first = albums.firstOrNull()
                if (first == null) {
                    clearCurrentAlbum()
                    return@launch
                }
                currentAlbumId = first.id
                _currAlbumId.value = first.id
                _currAlbumName.value = first.name
                _currAlbumResult.value = emptyList()
                loadFirstPage(first.id)
                _queryError.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "loadAlbum failed", e)
                _queryError.value = true
            } finally {
                if (version == queryVersion) {
                    _queryAttempted.value = true
                }
            }
        }
    }

    /** 切换相册：已加载过则直接复用；未加载过则拉第一页。 */
    fun updateAlbum(albumId: String) {
        val album = _albumResult.value.firstOrNull { it.id == albumId } ?: return
        if (currentAlbumId == albumId) {
            _currAlbumName.value = album.name
            return
        }
        currentAlbumId = albumId
        _currAlbumId.value = albumId
        _currAlbumName.value = album.name
        loadMoreJob?.cancel()
        _loadMoreError.value = false

        val cached = mediaMap[albumId]
        if (cached != null) {
            touchAlbum(albumId)
            // 暴露副本：mediaMap 里的 list 会在加载更多时原地 append，
            // 直接把同一个实例赋给 StateFlow 不会触发发射。
            _currAlbumResult.value = cached.toList()
            _hasMore.value = hasMoreMap[albumId] ?: false
            _isLoadingMore.value = false
            return
        }
        _currAlbumResult.value = emptyList()
        _hasMore.value = false
        touchAlbum(albumId)
        loadFirstPage(albumId)
    }

    /** 网格滚动到接近底部时调用；重复调用由 [isLoadingMore] 与 [hasMoreMap] 兜底。 */
    fun loadMore() {
        if (_isLoadingMore.value || _loadMoreError.value || !_hasMore.value) return
        val albumId = currentAlbumId ?: return
        val loaded = mediaMap[albumId] ?: return
        if (hasMoreMap[albumId] == false) return
        val version = ++albumLoadVersion
        _isLoadingMore.value = true
        loadMoreJob = scope.launch {
            try {
                val page = albumRepository.queryImages(
                    albumId = albumId,
                    offset = loaded.size,
                    limit = PAGE_SIZE,
                )
                if (version != albumLoadVersion || currentAlbumId != albumId) return@launch
                applyPage(albumId, page, reset = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "load more failed: $albumId", e)
                if (version == albumLoadVersion) _loadMoreError.value = true
            } finally {
                if (version == albumLoadVersion && currentAlbumId == albumId) {
                    _isLoadingMore.value = false
                }
            }
        }
    }

    /** 加载更多失败后的显式重试；首屏失败时重新走第一页。 */
    fun retryLoadMore() {
        val albumId = currentAlbumId ?: return
        _loadMoreError.value = false
        if (mediaMap[albumId] == null) {
            loadFirstPage(albumId)
        } else {
            _hasMore.value = hasMoreMap[albumId] ?: true
            loadMore()
        }
    }

    /** 按 uri 反查已加载的媒体；未加载过返回 null。 */
    fun mediaItem(uri: String): MediaItem? = mediaIndex[uri]

    /** 编辑保存后同步所有已加载列表与索引。 */
    fun updateUri(oldUri: Uri, newUri: Uri) {
        val oldStr = oldUri.toString()
        val newStr = newUri.toString()
        mediaMap.forEach { (_, list) ->
            val idx = list.indexOfFirst { it.uri.toString() == oldStr }
            if (idx >= 0) {
                list[idx] = list[idx].clone().apply { uri = newUri }
            }
        }
        val current = _currAlbumResult.value.toMutableList()
        val index = current.indexOfFirst { it.uri.toString() == oldStr }
        if (index >= 0) {
            current[index] = current[index].clone().apply { uri = newUri }
            _currAlbumResult.value = current
        }
        val item = mediaIndex.remove(oldStr)
        if (item != null) {
            item.uri = newUri
            mediaIndex[newStr] = item
        }
    }

    /**
     * 记录相册访问顺序，并在超过 [MAX_CACHED_ALBUMS] 时淘汰最久未访问的非当前相册。
     *
     * 只淘汰 mediaMap/hasMoreMap 与 mediaIndex 里的条目；当前相册永远保留。
     * 被淘汰相册的选中图仍可通过 uri 预览，只是退回不带尺寸信息的 MediaItem。
     */
    private fun touchAlbum(albumId: String) {
        albumOrder.remove(albumId)
        albumOrder.addLast(albumId)
        while (albumOrder.size > MAX_CACHED_ALBUMS) {
            val oldest = albumOrder.removeFirst()
            if (oldest == currentAlbumId) {
                albumOrder.addLast(oldest)
                continue
            }
            mediaMap.remove(oldest)
            hasMoreMap.remove(oldest)
            rebuildMediaIndex()
        }
    }

    private fun rebuildMediaIndex() {
        mediaIndex.clear()
        mediaMap.values.forEach { list ->
            list.forEach { item -> mediaIndex[item.uri.toString()] = item }
        }
    }

    /** 进入图片流程时归零；取消在途查询与分页。 */
    fun reset() {
        queryJob?.cancel()
        loadMoreJob?.cancel()
        queryVersion++
        albumLoadVersion++
        currentAlbumId = null
        mediaMap.clear()
        mediaIndex.clear()
        hasMoreMap.clear()
        albumOrder.clear()
        _albumResult.value = emptyList()
        _currAlbumResult.value = emptyList()
        _currAlbumId.value = ""
        _currAlbumName.value = ""
        _hasMore.value = false
        _isLoadingMore.value = false
        _loadMoreError.value = false
        _queryAttempted.value = false
        _queryError.value = false
    }

    private fun clearCurrentAlbum() {
        currentAlbumId = null
        _currAlbumId.value = ""
        _currAlbumName.value = ""
        _currAlbumResult.value = emptyList()
        _hasMore.value = false
        _isLoadingMore.value = false
    }

    private fun loadFirstPage(albumId: String) {
        loadMoreJob?.cancel()
        val version = ++albumLoadVersion
        _isLoadingMore.value = true
        _hasMore.value = false
        _loadMoreError.value = false
        loadMoreJob = scope.launch {
            try {
                val page = albumRepository.queryImages(
                    albumId = albumId,
                    offset = 0,
                    limit = PAGE_SIZE,
                )
                if (version != albumLoadVersion || currentAlbumId != albumId) return@launch
                applyPage(albumId, page, reset = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "load first page failed: $albumId", e)
                if (version == albumLoadVersion) _loadMoreError.value = true
            } finally {
                if (version == albumLoadVersion && currentAlbumId == albumId) {
                    _isLoadingMore.value = false
                }
            }
        }
    }

    private suspend fun applyPage(albumId: String, page: AlbumPage, reset: Boolean) {
        val beans = withContext(mapDispatcher) {
            page.images.map { image ->
                MediaItem(
                    name = image.name,
                    uri = image.uri.toUri(),
                    width = image.width,
                    height = image.height,
                    mimeType = image.mimeType,
                )
            }
        }
        if (reset) {
            mediaMap[albumId] = beans.toMutableList()
        } else {
            mediaMap.getOrPut(albumId) { mutableListOf() }.addAll(beans)
        }
        beans.forEach { item -> mediaIndex[item.uri.toString()] = item }
        hasMoreMap[albumId] = page.hasMore
        touchAlbum(albumId)
        if (currentAlbumId == albumId) {
            // 复制快照：append 后仍是同一个 MutableList，直接赋值不会让 StateFlow 发射。
            _currAlbumResult.value = mediaMap[albumId].orEmpty().toList()
            _hasMore.value = page.hasMore
        }
        Log.d(
            TAG,
            "album=$albumId loaded=${mediaMap[albumId].orEmpty().size} hasMore=${page.hasMore}",
        )
    }
}

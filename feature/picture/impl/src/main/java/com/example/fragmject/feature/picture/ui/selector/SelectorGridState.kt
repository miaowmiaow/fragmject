package com.example.fragmject.feature.picture.ui.selector

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.example.fragmject.feature.picture.model.MediaItem

/** 选择网格的展示数据：已加载页、分页状态与选中态。 */
@Immutable
internal data class SelectorGridState(
    val albumId: String,
    val items: List<MediaItem>,
    val hasMore: Boolean,
    val isLoadingMore: Boolean,
    val loadMoreError: Boolean,
    val selectedUriSet: Set<String>,
    val selectPositionMap: Map<String, Int>,
)

/** 选择网格的交互：拍照、勾选、加载更多与失败重试。 */
@Stable
internal class SelectorGridActions(
    val onTakePicture: () -> Unit,
    val onToggleSelection: (String) -> Unit,
    val onLoadMore: () -> Unit,
    val onRetryLoadMore: () -> Unit,
)

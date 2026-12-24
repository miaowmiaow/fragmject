package com.miaowmiaow.core.ui.components

import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.miaowmiaow.core.designsystem.AppColors
import com.miaowmiaow.core.ui.R

/**
 * Paging 3 版下拉刷新 & 加载更多容器（纯列表）。
 *
 * 只负责「下拉刷新 + 列表 + 追加态」。首屏的加载/空/错误三态由 [ContentStateBox] 承载，
 * 调用方通过 [contentPhase] 从 [LazyPagingItems] 推导三态后在外层组合。
 *
 * @param pagingItems 由 collectAsLazyPagingItems() 得到的可分页数据
 * @param itemContent 列表项渲染
 */
@Composable
fun <T : Any> PagingSwipeRefreshBox(
    pagingItems: LazyPagingItems<T>,
    modifier: Modifier = Modifier,
    threshold: Dp = 100.dp,
    enablePullRefresh: Boolean = true,
    onRefresh: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    key: ((item: T) -> Any)? = null,
    /**
     * 需要 index 参与 key 的场景（例如服务端 id 可能重复/缺省）。
     * 优先于 [key]；占位项回退到 index，避免重复 key。
     */
    keyWithIndex: ((index: Int, item: T) -> Any)? = null,
    contentType: (item: T) -> Any? = { null },
    headerContent: (LazyListScope.() -> Unit)? = null,
    itemContent: @Composable LazyItemScope.(item: T) -> Unit,
) {
    val refreshState = pagingItems.loadState.refresh
    val appendState = pagingItems.loadState.append
    val state = rememberPullToRefreshState()
    val thresholdPx = with(LocalDensity.current) { threshold.toPx() }
    // 仅用户主动下拉刷新时才显示刷新指示器；初始加载/搜索等程序触发的 refresh
    // 由外层 ContentStateBox 的骨架屏表达，二者不应叠加。
    var isPullRefreshing by remember { mutableStateOf(false) }
    val isRefreshLoading = refreshState is LoadState.Loading
    LaunchedEffect(isRefreshLoading) {
        if (!isRefreshLoading) {
            isPullRefreshing = false
        }
    }
    Box(
        modifier = modifier
            .pullToRefresh(
                state = state,
                isRefreshing = isPullRefreshing,
                onRefresh = {
                    isPullRefreshing = true
                    pagingItems.refresh()
                    onRefresh?.invoke()
                },
                enabled = enablePullRefresh,
            )
            .clipToBounds()
            .background(AppColors.refreshContainer)
            .graphicsLayer {
                translationY = state.distanceFraction * thresholdPx
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        RefreshIndicator(isPullRefreshing, threshold) { state.distanceFraction }
        Box(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = verticalArrangement,
            ) {
                headerContent?.invoke(this)
                items(
                    count = pagingItems.itemCount,
                    key = if (keyWithIndex != null) {
                        { index ->
                            pagingItems.peek(index)
                                ?.let { keyWithIndex(index, it) }
                                ?: index
                        }
                    } else {
                        pagingItems.itemKey(key)
                    },
                    contentType = pagingItems.itemContentType(contentType),
                ) { index ->
                    pagingItems[index]?.let { itemContent(it) }
                }
                item {
                    AppendStateFooter(appendState) { pagingItems.retry() }
                }
            }
        }
    }
}

/**
 * 从 [LazyPagingItems] 推导首屏内容四态。
 *
 * 判定逻辑（含「首帧不算空态」的原因）见 [contentPhaseOf]，这里只做转发。
 */
fun <T : Any> LazyPagingItems<T>.contentPhase(): ContentPhase =
    contentPhaseOf(loadState, itemCount)

/**
 * Paging 底部追加态指示器。
 *
 * 区分 [LoadState] 的追加态：
 * - [LoadState.Loading]：正在加载下一页
 * - [LoadState.Error]：加载失败，点击可重试
 * - [LoadState.NotLoading] 且到底：没有更多了
 * - [LoadState.NotLoading] 且未到底：不渲染（等待 LazyColumn 滚动触发下一页）
 */
@Composable
private fun AppendStateFooter(
    appendState: LoadState,
    onRetry: () -> Unit,
) {
    when (appendState) {
        is LoadState.Loading -> FooterText(stringResource(R.string.common_loading_more))
        is LoadState.Error ->
            FooterText(stringResource(R.string.common_load_failed_retry), onClick = onRetry)
        is LoadState.NotLoading ->
            if (appendState.endOfPaginationReached) {
                FooterText(stringResource(R.string.common_no_more))
            }
    }
}

@Composable
private fun FooterText(
    text: String,
    onClick: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(8.dp)
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            color = AppColors.refreshHintText,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

private val RefreshingResIds by lazy {
    listOf(
        R.mipmap.refreshing_1,
        R.mipmap.refreshing_2,
        R.mipmap.refreshing_3,
        R.mipmap.refreshing_4,
        R.mipmap.refreshing_5,
        R.mipmap.refreshing_6,
        R.mipmap.refreshing_7,
        R.mipmap.refreshing_8,
        R.mipmap.refreshing_9,
        R.mipmap.refreshing_10,
        R.mipmap.refreshing_11,
        R.mipmap.refreshing_12,
        R.mipmap.refreshing_13,
        R.mipmap.refreshing_14,
        R.mipmap.refreshing_15,
        R.mipmap.refreshing_16,
        R.mipmap.refreshing_17,
        R.mipmap.refreshing_18,
        R.mipmap.refreshing_19,
        R.mipmap.refreshing_20,
        R.mipmap.refreshing_21,
        R.mipmap.refreshing_22,
        R.mipmap.refreshing_23,
        R.mipmap.refreshing_24,
        R.mipmap.refreshing_25,
        R.mipmap.refreshing_26,
        R.mipmap.refreshing_27,
        R.mipmap.refreshing_28,
        R.mipmap.refreshing_29,
        R.mipmap.refreshing_30,
        R.mipmap.refreshing_31,
        R.mipmap.refreshing_32,
        R.mipmap.refreshing_33,
        R.mipmap.refreshing_34,
        R.mipmap.refreshing_35,
        R.mipmap.refreshing_36,
        R.mipmap.refreshing_37,
    )
}

/**
 * 下拉刷新动图帧的进程级缓存。
 *
 * 37 张 550×550 webp 解码成本约百毫秒级；此前在每个列表页的 `remember(resources)` 里
 * 同步解码，页面每次离开再返回（如点进详情后返回）都会在主线程重新解码一遍，
 * 返回转场的首帧被堵住，用户看到的是「卡一下、没有返回动画」。
 * 改为进程内按密度缓存 + 后台线程解码，重复进入页面直接命中缓存。
 */
private object RefreshFramesCache {
    private class Entry(val densityDpi: Int, val frames: List<ImageBitmap>)

    @Volatile
    private var cached: Entry? = null

    fun peek(resources: Resources): List<ImageBitmap> {
        val densityDpi = resources.configuration.densityDpi
        return cached?.takeIf { it.densityDpi == densityDpi }?.frames.orEmpty()
    }

    suspend fun load(resources: Resources): List<ImageBitmap> {
        val hit = peek(resources)
        if (hit.isNotEmpty()) return hit
        val densityDpi = resources.configuration.densityDpi
        return withContext(Dispatchers.Default) {
            synchronized(this@RefreshFramesCache) {
                val again = peek(resources)
                again.ifEmpty {
                    val options = BitmapFactory.Options().apply { inSampleSize = 2 }
                    val decoded = RefreshingResIds.mapNotNull { resId ->
                        BitmapFactory.decodeResource(resources, resId, options)?.asImageBitmap()
                    }
                    if (decoded.isNotEmpty()) cached = Entry(densityDpi, decoded)
                    decoded
                }
            }
        }
    }
}

@Composable
fun RefreshIndicator(
    isRefreshing: Boolean,
    threshold: Dp = PullToRefreshDefaults.PositionalThreshold,
    distanceFraction: () -> Float,
) {
    val loadingHeightPx = with(LocalDensity.current) { threshold.toPx() }
    // LocalResources 会随 Configuration（密度/语言等）变化而更新，作为 remember 的 key
    // 保证配置变更后重新解码，而不是继续复用旧密度下解码出的位图。
    val resources = LocalResources.current
    var frames by remember(resources) { mutableStateOf(RefreshFramesCache.peek(resources)) }
    val currentRefreshing by rememberUpdatedState(isRefreshing)
    LaunchedEffect(resources) {
        if (frames.isNotEmpty()) return@LaunchedEffect
        // 仅在真正开始下拉/刷新时才在后台解码帧资源，正常打开/返回列表页不做任何解码。
        snapshotFlow { currentRefreshing || distanceFraction() > 0f }
            .first { it }
        frames = RefreshFramesCache.load(resources)
    }

    // 仅在下拉刷新进行中才创建无限动画；动画值只在 Canvas 的 draw 阶段读取，
    // 拖动/刷新期间不再触发组合。
    val frame: State<Float>? = if (isRefreshing && frames.isNotEmpty()) {
        val infiniteTransition = rememberInfiniteTransition(label = "SwipeRefresh")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = frames.size.toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "loadingAnimate",
        )
    } else {
        null
    }

    Canvas(
        modifier = Modifier
            .graphicsLayer {
                val position = distanceFraction() * loadingHeightPx
                translationY = (-position - loadingHeightPx) * 0.5f
            }
            .size(threshold),
    ) {
        if (frames.isEmpty()) return@Canvas
        val position = distanceFraction() * loadingHeightPx
        val index = frame?.value?.toInt()?.mod(frames.size)
            ?: (position * 0.5f).toInt().mod(frames.size)
        drawImage(
            image = frames[index],
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        )
    }
}

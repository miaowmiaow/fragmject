package com.example.fragmject.core.ui.components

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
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
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.example.fragmject.core.designsystem.AppColors
import com.example.fragmject.core.ui.R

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

    // 帧资源一次性解码并复用；inSampleSize=2 把 xxhdpi 的 550×550 webp 降到约 275×275，
    // 37 帧的解码内存从约 45MB 降到约 11MB，仍覆盖 100dp 的显示尺寸。
    val frames = remember(resources) {
        val options = BitmapFactory.Options().apply { inSampleSize = 2 }
        RefreshingResIds.mapNotNull { resId ->
            BitmapFactory.decodeResource(resources, resId, options)?.asImageBitmap()
        }
    }
    if (frames.isEmpty()) return

    // 仅在下拉刷新进行中才创建无限动画；动画值只在 Canvas 的 draw 阶段读取，
    // 拖动/刷新期间不再触发组合。
    val frame: State<Float>? = if (isRefreshing) {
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
        val position = distanceFraction() * loadingHeightPx
        val index = frame?.value?.toInt()?.mod(frames.size)
            ?: (position * 0.5f).toInt().mod(frames.size)
        drawImage(
            image = frames[index],
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        )
    }
}

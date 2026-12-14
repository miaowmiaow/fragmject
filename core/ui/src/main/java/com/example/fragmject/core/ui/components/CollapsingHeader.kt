package com.example.fragmject.core.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.fragmject.core.designsystem.AppColors
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

/**
 * 创建折叠头部状态。默认标题栏 45dp、目标展开高度 100dp。
 */
@Composable
fun rememberCollapsingHeaderState(
    titleBarSize: Dp = 45.dp,
    targetHeight: Dp = 100.dp,
): CollapsingHeaderState {
    val density = LocalDensity.current
    val titleBarSizePx = with(density) { titleBarSize.roundToPx().toFloat() }
    val targetHeightPx = with(density) { targetHeight.roundToPx().toFloat() }
    val targetPercent = remember { Animatable(1f) }
    val targetPercentValue = remember { mutableFloatStateOf(1f) }
    // 单一动画协程：滚动只更新目标值，collectLatest 取消上一次动画，
    // 不再在每帧 onPreScroll 里 launch 新协程。
    LaunchedEffect(targetPercent) {
        snapshotFlow { targetPercentValue.floatValue }
            .collectLatest { target -> targetPercent.animateTo(target) }
    }
    val nestedScrollConnection = remember(targetPercentValue, targetHeightPx) {
        createCollapsingNestedScrollConnection(targetHeightPx, targetPercentValue)
    }
    return remember(
        titleBarSize,
        targetHeight,
        titleBarSizePx,
        targetHeightPx,
        targetPercent,
        nestedScrollConnection,
    ) {
        CollapsingHeaderState(
            titleBarSize = titleBarSize,
            targetHeight = targetHeight,
            titleBarSizePx = titleBarSizePx,
            targetHeightPx = targetHeightPx,
            targetPercent = targetPercent,
            nestedScrollConnection = nestedScrollConnection,
        )
    }
}

private fun createCollapsingNestedScrollConnection(
    targetHeightPx: Float,
    targetPercentValue: MutableFloatState,
): NestedScrollConnection = object : NestedScrollConnection {
    var dyConsumed = 0f

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val delta = available.y
        dyConsumed += delta
        dyConsumed = dyConsumed.coerceAtMost(0f)
        val percent = dyConsumed / targetHeightPx
        // 只写目标值；动画由 rememberCollapsingHeaderState 里的单一协程驱动，
        // 避免滚动阶段每帧创建一个新协程。
        targetPercentValue.floatValue = 1 - abs(percent.coerceIn(-1f, 0f))
        return if (percent > -1 && percent < 0) Offset(0f, delta) else Offset.Zero
    }
}

/**
 * 折叠头部容器：背景 + 状态栏 padding + 高度动画 + 返回按钮 + 自定义内容。
 *
 * @param actions 右上角操作区（在 [BoxScope] 内，需自行 align）
 * @param content 居中自定义内容（在 [BoxScope] 内，需自行 align）
 */
@Composable
fun CollapsingHeader(
    state: CollapsingHeaderState,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .background(AppColors.theme)
            .statusBarsPadding()
            .fillMaxWidth()
            // 高度在 layout 阶段读取 Animatable：折叠时只触发重新布局，
            // 不再每帧重组 actions/content 子树。
            .layout { measurable, constraints ->
                val height = (
                    state.titleBarSize + state.targetHeight * state.targetPercent.value
                    ).roundToPx()
                val placeable = measurable.measure(
                    constraints.copy(minHeight = height, maxHeight = height),
                )
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
    ) {
        IconButton(
            modifier = Modifier.height(state.titleBarSize),
            onClick = onNavigateUp,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        actions()
        content()
    }
}

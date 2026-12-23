package com.miaowmiaow.feature.user.ui.setting.components

import android.annotation.SuppressLint
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.flow.collectLatest

/**
 * 掘金上看到 clwater 写的效果很棒，非常适合用来做暗夜模式
 * 基于此封装成 NightSwitchButton 方便使用
 * 文章地址：https://juejin.cn/post/7225454746949615673
 */
@SuppressLint("UnusedBoxWithConstraintsScope", "FrequentlyChangingValue")
@Composable
fun NightSwitchButton(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier) {
        val canvasWidth = maxWidth
        val canvasHeight = maxHeight
        val canvasRadius = canvasHeight / 2f
        val minBound = 0f
        val maxBound = with(LocalDensity.current) { (canvasWidth * 0.5f).toPx() }
        var forceAnimationCheck by remember { mutableStateOf(false) }
        val anchoredDraggableState = remember(maxBound) {
            AnchoredDraggableState(
                initialValue = checked,
                anchors = DraggableAnchors {
                    false at minBound
                    true at maxBound
                },
            )
        }
        val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
        val currentChecked by rememberUpdatedState(checked)
        LaunchedEffect(anchoredDraggableState) {
            snapshotFlow { anchoredDraggableState.currentValue }
                .collectLatest { newValue ->
                    if (currentChecked != newValue) {
                        currentOnCheckedChange?.invoke(newValue)
                        forceAnimationCheck = !forceAnimationCheck
                    }
                }
        }
        LaunchedEffect(checked, forceAnimationCheck) {
            if (checked != anchoredDraggableState.currentValue) {
                anchoredDraggableState.animateTo(checked)
            }
        }
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .anchoredDraggable(
                    state = anchoredDraggableState,
                    orientation = Orientation.Horizontal,
                    enabled = onCheckedChange != null,
                )
                // 点击与拖动共存：toggleable 负责点按/无障碍语义，anchoredDraggable 负责拖动
                .toggleable(
                    value = checked,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = onCheckedChange != null,
                    role = Role.Switch,
                    onValueChange = { onCheckedChange?.invoke(it) },
                )
        ) {
            val progress = anchoredDraggableState.offset / maxBound
            val sharedTransition = rememberInfiniteTransition()
            Sky(progress, canvasWidth, canvasHeight, canvasRadius, sharedTransition)
            Cloud(progress, canvasWidth, canvasHeight, canvasRadius, sharedTransition)
            Stars(progress, canvasWidth, canvasHeight, canvasRadius)
            SunAndMoon(progress, canvasWidth, canvasHeight, canvasRadius, sharedTransition)
        }
    }
}


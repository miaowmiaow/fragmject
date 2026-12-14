package com.example.fragmject.feature.home.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import com.example.fragmject.core.ui.components.LoopHorizontalPager

@Composable
fun <T> BannerPager(
    data: List<T>?,
    pathMapping: (T) -> String,
    modifier: Modifier = Modifier,
    autoScrollEnabled: Boolean = true,
    onClick: (index: Int, item: T) -> Unit
) {
    if (data.isNullOrEmpty()) {
        return
    }
    // 预计算图片 URL 列表：content lambda 仍会随页面组合执行，但 pageOffset 改为
    // 在 graphicsLayer 的 draw 阶段读取，轮播动画不再触发每帧重组。
    val imageUrls = remember(data) { data.map(pathMapping) }
    LoopHorizontalPager(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 24.dp),
        data = data,
        indicator = true,
        autoScrollEnabled = autoScrollEnabled,
    ) { page, pageOffset, item ->
        AsyncImage(
            model = imageUrls[page],
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .graphicsLayer {
                    lerp(
                        start = 0.95f,
                        stop = 1f,
                        fraction = 1f - pageOffset().coerceIn(0f, 1f)
                    ).also { scale ->
                        scaleX = scale
                        scaleY = scale
                    }
                }
                .clip(RoundedCornerShape(5.dp))
                .clipToBounds()
                .clickable { onClick(page, item) }
                .fillMaxSize()
                .aspectRatio(16f / 9f)
        )
    }
}
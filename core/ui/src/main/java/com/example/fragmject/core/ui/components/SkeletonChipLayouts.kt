package com.example.fragmject.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexBoxConfig
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val SkeletonChipWrapConfig = FlexBoxConfig { wrap(FlexWrap.Wrap) }

/**
 * 「左侧分类列 + 右侧标签网格」布局的骨架屏（导航页「导航」分区）。
 *
 * 整屏共享一个 shimmer 动画；左侧模拟 100dp 分类列，右侧模拟自适应网格里的胶囊标签。
 */
@Composable
fun SkeletonSplitChipGrid(
    modifier: Modifier = Modifier,
    sidebarItems: Int = 9,
    gridItems: Int = 12,
) {
    val shimmerProgress = rememberShimmerProgress()
    Row(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .width(100.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surfaceContainer),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            repeat(sidebarItems) { index ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(45.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .width(48.dp)
                            .height(12.dp),
                        shimmerProgress = shimmerProgress,
                        shimmerPhase = shimmerPhaseOf(index),
                    )
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 120.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(gridItems) { index ->
                SkeletonBlock(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    shimmerProgress = shimmerProgress,
                    shimmerPhase = shimmerPhaseOf(sidebarItems + index),
                    shape = RoundedCornerShape(50),
                )
            }
        }
    }
}

/**
 * 「分组标题 + 换行胶囊标签」布局的骨架屏（导航页「体系」分区）。
 *
 * 每组一行窄标题占位 + 若干宽度错落的胶囊标签占位，共享一个 shimmer 动画。
 */
@Composable
fun SkeletonChipSections(
    modifier: Modifier = Modifier,
    sectionCount: Int = 4,
) {
    val shimmerProgress = rememberShimmerProgress()
    val chipWidths = listOf(84, 112, 68, 96, 76, 104, 60, 88, 72)
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(sectionCount) { sectionIndex ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 15.dp)
                        .height(22.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .width(64.dp)
                            .height(14.dp),
                        shimmerProgress = shimmerProgress,
                        shimmerPhase = shimmerPhaseOf(sectionIndex * 10),
                    )
                }
                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = SkeletonChipWrapConfig,
                ) {
                    chipWidths.forEachIndexed { chipIndex, width ->
                        Box(
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 4.dp),
                        ) {
                            SkeletonBlock(
                                modifier = Modifier
                                    .width(width.dp)
                                    .height(40.dp),
                                shimmerProgress = shimmerProgress,
                                shimmerPhase = shimmerPhaseOf(sectionIndex * 10 + chipIndex + 1),
                                shape = RoundedCornerShape(50),
                            )
                        }
                    }
                }
            }
        }
    }
}

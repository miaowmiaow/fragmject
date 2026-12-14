package com.example.fragmject.feature.user.ui.mycoin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.fragmject.core.designsystem.AppColors
import com.example.fragmject.core.designsystem.AppTheme
import com.example.fragmject.core.designsystem.NAV_TRANSITION_DURATION_MS
import com.example.fragmject.core.model.MyCoin
import com.example.fragmject.core.navigation.contract.LocalNavigators
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.ui.components.CollapsingHeader
import com.example.fragmject.core.ui.components.CollapsingHeaderState
import com.example.fragmject.core.ui.components.ContentStateBox
import com.example.fragmject.core.ui.components.PagingSwipeRefreshBox
import com.example.fragmject.core.ui.components.contentPhase
import com.example.fragmject.core.ui.components.rememberCollapsingHeaderState
import com.example.fragmject.feature.user.impl.R
import kotlin.math.roundToInt

@Composable
fun MyCoinScreen(
    viewModel: MyCoinViewModel = hiltViewModel(),
) {
    val userNavigator = LocalNavigators.current.user
    val onNavigateUp = LocalOnNavigateUp.current
    val collapsingHeaderState = rememberCollapsingHeaderState()
    val coin by viewModel.coin.collectAsStateWithLifecycle()
    val loadFailed by viewModel.loadFailed.collectAsStateWithLifecycle()
    val pagingItems = viewModel.pagingFlow.collectAsLazyPagingItems()
    Scaffold(
        modifier = Modifier.nestedScroll(collapsingHeaderState.nestedScrollConnection),
        topBar = {
            CollapsingHeader(
                state = collapsingHeaderState,
                onNavigateUp = onNavigateUp,
                actions = {
                    if (loadFailed) {
                        Text(
                            text = stringResource(R.string.user_retry),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 12.dp, end = 44.dp)
                                .clickable(onClick = viewModel::retry)
                                .padding(8.dp),
                        )
                    }
                    MyCoinRankAction(
                        state = collapsingHeaderState,
                        onClick = userNavigator::openRank,
                    )
                },
            ) {
                MyCoinCollapsingTitle(
                    // 拉取失败显示 "--"，不能与真实 0 积分混淆
                    coinCount = if (loadFailed) "--" else coin.coinCount,
                    state = collapsingHeaderState,
                )
            }
        },
    ) { innerPadding ->
        MyCoinList(pagingItems = pagingItems, innerPadding = innerPadding)
    }
}

/** 右上角排行榜入口。 */
@Composable
private fun BoxScope.MyCoinRankAction(
    state: CollapsingHeaderState,
    onClick: () -> Unit,
) {
    IconButton(
        modifier = Modifier
            .height(state.titleBarSize)
            .align(Alignment.TopEnd),
        onClick = onClick
    ) {
        Icon(
            painter = painterResource(R.mipmap.ic_rank),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

/**
 * 折叠头部里的「我的积分」与积分总数。
 *
 * 折叠态两段文字同排：标签贴着返回按钮，积分数紧跟标签实测宽度之后；展开态上下分行各自居中。
 * 因为积分数的位置依赖标签的实测宽度，所以用一个 [Layout] 同时摆放两者，而不是各自 `offset`
 * （旧写法把标签宽度写死进偏移量，字号放大后会压住返回按钮，见 [MyCoinTitleGeometry]）。
 * 折叠进度在 layout 阶段读取；积分数字号随进度变化，仍在组合阶段读取（与旧行为一致）。
 */
@Composable
private fun BoxScope.MyCoinCollapsingTitle(
    coinCount: String,
    state: CollapsingHeaderState,
) {
    val textColor = MaterialTheme.colorScheme.onPrimaryContainer
    // 字号按 5% 量化：折叠动画每帧变化约 60 次，直接读 Animatable 会让这段
    // 64sp 文本每帧重新 measure；量化后只在跨越 5% 步进时重组。
    val fontSizeScale by remember(state) {
        derivedStateOf {
            val raw = state.targetPercent.value.coerceIn(0.25f, 1f)
            (raw * 20f).roundToInt() / 20f
        }
    }
    Layout(
        content = {
            Text(
                text = stringResource(R.string.user_my_coin),
                maxLines = 1,
                fontSize = 16.sp,
                color = textColor,
            )
            Text(
                text = coinCount,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 64.sp * fontSizeScale,
                color = textColor,
            )
        },
        modifier = Modifier.matchParentSize(),
    ) { measurables, constraints ->
        val boxWidth = constraints.maxWidth
        val boxHeight = constraints.maxHeight
        val percent = state.targetPercent.value.coerceIn(0f, 1f)
        val geometry = MyCoinTitleGeometry(
            boxWidth = boxWidth.toFloat(),
            // 返回按钮 / 排行榜按钮都是 IconButton 的最小交互尺寸 48dp
            startInset = 48.dp.toPx(),
            endInset = 48.dp.toPx(),
            gap = 10.dp.toPx(),
            sidePadding = 16.dp.toPx(),
        )
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val label = measurables[0].measure(loose)
        val labelWidth = label.width.toFloat()
        val number = measurables[1].measure(
            loose.copy(maxWidth = geometry.numberMaxWidth(percent, labelWidth).roundToInt()),
        )
        layout(boxWidth, boxHeight) {
            // 竖向：两段文字都以容器中线为基准，标签展开时上移一个标题栏高度，积分数下移 10dp
            label.place(
                x = geometry.labelLeft(percent, labelWidth).roundToInt(),
                y = (boxHeight - label.height) / 2 - (state.titleBarSizePx * percent).roundToInt(),
            )
            number.place(
                x = geometry.numberLeft(percent, labelWidth, number.width.toFloat()).roundToInt(),
                y = (boxHeight - number.height) / 2 + (10.dp.toPx() * percent).roundToInt(),
            )
        }
    }
}

/** 积分明细列表。 */
@Composable
private fun MyCoinList(
    pagingItems: LazyPagingItems<MyCoin>,
    innerPadding: PaddingValues,
) {
    ContentStateBox(
        phase = pagingItems.contentPhase(),
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
        minShowMillis = NAV_TRANSITION_DURATION_MS,
        onRetry = { pagingItems.retry() },
    ) {
        PagingSwipeRefreshBox(
            pagingItems = pagingItems,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            key = { it.id },
        ) { item ->
            MyCoinRow(item)
        }
    }
}

/** 单条积分记录：标题/时间 + 积分数。 */
@Composable
private fun MyCoinRow(item: MyCoin) {
    Row(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .fillMaxWidth()
            .padding(10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(
                text = item.getTitle(),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSecondary,
            )
            Text(
                text = item.getTime(),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onTertiary,
            )
        }
        Text(
            text = item.coinCount,
            fontSize = 14.sp,
            color = AppColors.orange,
        )
    }
    HorizontalDivider()
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun MyCoinScreenPreview() {
    AppTheme { MyCoinScreen() }
}

/**
 * MyCoin 的 UI 展示扩展：从 desc 中解析出时间与标题。
 *
 * 只在本 Screen 内使用，故为 private（原先是独立文件里的 public 扩展，
 * 会让「只服务于一个页面」的格式化逻辑看起来像可复用工具）。
 * 保持在 feature:user 的 UI 层（而非 core:model），避免领域模型承载字符串解析展示逻辑。
 */
private fun MyCoin.getTime(): String = desc.substring(0, secondSpace())

private fun MyCoin.getTitle(): String = desc.substring(secondSpace() + 1)

private fun MyCoin.firstSpace(): Int = desc.indexOf(" ")

private fun MyCoin.secondSpace(): Int = desc.indexOf(" ", firstSpace() + 1)

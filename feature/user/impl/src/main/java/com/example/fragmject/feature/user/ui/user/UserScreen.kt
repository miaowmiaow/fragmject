package com.example.fragmject.feature.user.ui.user

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.fragmject.core.designsystem.AppTheme
import com.example.fragmject.core.designsystem.NAV_TRANSITION_DURATION_MS
import com.example.fragmject.core.model.Article
import com.example.fragmject.core.model.Coin
import com.example.fragmject.core.navigation.contract.LocalNavigators
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.ui.components.CollapsingHeader
import com.example.fragmject.core.ui.components.CollapsingHeaderState
import com.example.fragmject.core.ui.components.CollectInteraction
import com.example.fragmject.core.ui.components.ContentStateBox
import com.example.fragmject.core.ui.components.FeedCard
import com.example.fragmject.core.ui.components.PagingSwipeRefreshBox
import com.example.fragmject.core.ui.components.contentPhase
import com.example.fragmject.core.ui.components.rememberCollapsingHeaderState
import com.example.fragmject.core.ui.components.rememberCollectInteraction
import com.example.fragmject.core.ui.mapper.rememberArticleFeedData
import com.example.fragmject.core.ui.utils.AvatarUtils
import com.example.fragmject.core.ui.utils.getScreenWidth
import kotlin.math.roundToInt
import androidx.compose.ui.res.stringResource
import com.example.fragmject.feature.user.impl.R

/** 头像折叠后的最小缩放（相对标题栏高度）；昵称的避让位置依赖它，所以提成共用常量。 */
private const val AVATAR_MIN_SCALE = 0.75f

@Composable
fun UserScreen(
    userId: String,
    viewModel: UserViewModel = hiltViewModel(key = userId),
) {
    val coin by viewModel.coin.collectAsStateWithLifecycle()
    val onNavigateUp = LocalOnNavigateUp.current
    val pagingItems = viewModel.pagingFlow.collectAsLazyPagingItems()
    val collectInteraction = rememberCollectInteraction(viewModel.collectState)
    LaunchedEffect(userId) { viewModel.init(userId) }
    val context = LocalContext.current
    val density = LocalDensity.current
    val sw = context.getScreenWidth()
    val collapsingHeaderState = rememberCollapsingHeaderState()
    val avatarOffsetXPx = (sw - collapsingHeaderState.titleBarSizePx) / 2
    Scaffold(
        modifier = Modifier.nestedScroll(collapsingHeaderState.nestedScrollConnection),
        topBar = {
            CollapsingHeader(
                state = collapsingHeaderState,
                onNavigateUp = onNavigateUp,
            ) {
                UserHeaderContent(
                    coin = coin,
                    avatarOffsetXPx = avatarOffsetXPx,
                    state = collapsingHeaderState,
                    density = density,
                )
            }
        },
    ) { innerPadding ->
        key(userId) {
            UserArticleList(
                pagingItems = pagingItems,
                collectInteraction = collectInteraction,
                innerPadding = innerPadding,
            )
        }
    }
}

/** 折叠头部：头像 + 昵称 + 积分，随折叠进度收缩位移。 */
@Composable
private fun BoxScope.UserHeaderContent(
    coin: Coin,
    avatarOffsetXPx: Float,
    state: CollapsingHeaderState,
    density: Density,
) {
    Image(
        painter = painterResource(id = AvatarUtils.avatarResId(coin.userId)),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .offset {
                val percent = state.targetPercent.value
                IntOffset(
                    x = -((avatarOffsetXPx - state.titleBarSizePx) * (1 - percent)).toInt(),
                    y = 0,
                )
            }
            .clip(CircleShape)
            .size(state.titleBarSize * state.targetPercent.value.coerceAtLeast(AVATAR_MIN_SCALE))
            .align(Alignment.Center)
    )
    // 昵称：折叠态紧贴头像右侧、单行省略；展开态居中显示在头像下方。
    // 不能再用「文字中心 + 固定偏移」，长昵称会向两侧对称撑开而盖住头像和返回按钮（见 NicknameGeometry）。
    // 折叠进度只在 layout 阶段读取，拖动过程中不触发重组。
    Text(
        text = coin.nickname,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        fontSize = 16.sp,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .layout { measurable, constraints ->
                val boxWidth = constraints.maxWidth
                val percent = state.targetPercent.value.coerceIn(0f, 1f)
                val geometry = NicknameGeometry(
                    boxWidth = boxWidth.toFloat(),
                    // 与上面头像的偏移公式一致：折叠态头像中心 = 容器中心 -（avatarOffsetXPx - 标题栏）
                    avatarCenterX = boxWidth / 2f - (avatarOffsetXPx - state.titleBarSizePx),
                    avatarHalf = state.titleBarSizePx * AVATAR_MIN_SCALE / 2f,
                    gap = 8.dp.toPx(),
                    endPadding = 12.dp.toPx(),
                    sidePadding = 16.dp.toPx(),
                )
                val placeable = measurable.measure(
                    constraints.copy(minWidth = 0, maxWidth = geometry.maxWidth(percent).roundToInt()),
                )
                layout(boxWidth, placeable.height) {
                    placeable.place(
                        x = geometry.left(percent, placeable.width.toFloat()).roundToInt(),
                        y = (35.dp.toPx() * percent).roundToInt(),
                    )
                }
            }
            .align(Alignment.Center),
    )
    Text(
        text = stringResource(R.string.user_coin_badge, coin.coinCount),
        modifier = Modifier
            .offset {
                IntOffset(
                    x = 0,
                    y = (with(density) { 55.dp.roundToPx() } * state.targetPercent.value).toInt()
                )
            }
            .graphicsLayer {
                alpha = state.targetPercent.value
            }
            .align(Alignment.Center),
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
    )
}

/** 用户分享的文章列表。 */
@Composable
private fun UserArticleList(
    pagingItems: LazyPagingItems<Article>,
    collectInteraction: CollectInteraction,
    innerPadding: PaddingValues,
) {
    val articleNavigator = LocalNavigators.current.article
    val homeNavigator = LocalNavigators.current.home
    val userNavigator = LocalNavigators.current.user
    val pictureNavigator = LocalNavigators.current.picture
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
            contentPadding = PaddingValues(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            key = { it.id },
        ) { item ->
            FeedCard(
                data = rememberArticleFeedData(item, collectInteraction.overrides),
                onItemClick = { articleNavigator.openArticle(it) },
                onUserClick = { userNavigator.openUserProfile(it) },
                onFooterClick = { homeNavigator.openSystemTree(it) },
                onToggleClick = collectInteraction.onToggleClick,
                onCoverClick = { url -> pictureNavigator.openPicturePreview(listOf(url)) },
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun UserScreenPreview() {
    AppTheme { UserScreen("0") }
}

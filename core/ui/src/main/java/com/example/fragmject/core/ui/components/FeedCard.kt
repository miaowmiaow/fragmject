package com.example.fragmject.core.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.fragmject.core.ui.R

/**
 * 通用信息流卡片组件——零业务语义、零模型依赖。
 *
 * 由 ArticleCard 泛化而来：移除文章特有的「章节 / 新 / 置顶 / 分类」等业务概念，
 * 统一抽象为 footer（底部信息 + 可点击项）与 footerBadges（角标）两个通用槽位。
 * 所有业务语义由调用方在映射层（Article → FeedCardUIState）翻译。
 *
 * @param data          卡片展示数据（[FeedCardUIState]）
 * @param onItemClick   点击卡片主体 → 参数为跳转链接 link
 * @param onUserClick   点击头像 → 参数为 userId
 * @param onFooterClick 点击底部信息/角标区域 → 参数为 footerId
 * @param onToggleClick 点击选中切换按钮 → 参数为 (id, 选中态)
 * @param onCoverClick  点击右侧封面图 → 参数为 coverUrl（留给调用方去开预览页）
 * @param toggleCheckedIconRes   选中态切换按钮的图标（默认：勾选态方框）
 * @param toggleUncheckedIconRes 未选中态切换按钮的图标
 *
 * **图标为何是参数**：卡片本身不含「收藏」语义，按钮只表达「已选 / 未选」。
 * 默认值是通用勾选图标；调用方要表达收藏就传入自己的收藏图标，
 * 避免通用组件把业务图标写死（历史上这里是硬编码的 `ic_collect_*`）。
 */
@Composable
fun FeedCard(
    data: FeedCardUIState,
    modifier: Modifier = Modifier,
    onItemClick: (String) -> Unit = {},
    onUserClick: (String) -> Unit = {},
    onFooterClick: (String) -> Unit = {},
    onToggleClick: (String, Boolean) -> Unit = { _, _ -> },
    onCoverClick: (String) -> Unit = {},
    toggleCheckedIconRes: Int = R.mipmap.ic_toggle_checked,
    toggleUncheckedIconRes: Int = R.mipmap.ic_toggle_unchecked,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(FeedCardSpacing.cardCornerRadius))
            .clipToBounds()
            .clickable { onItemClick(data.link) }
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .fillMaxWidth()
    ) {
        FeedCardHeader(data = data, onUserClick = onUserClick)
        Spacer(Modifier.size(FeedCardSpacing.cardItemGap))
        FeedCardBody(data = data, onItemClick = onItemClick, onCoverClick = onCoverClick)
        Spacer(Modifier.size(FeedCardSpacing.cardSmallGap))
        FeedCardFooter(
            data = data,
            toggleResId = if (data.selected) toggleCheckedIconRes else toggleUncheckedIconRes,
            onFooterClick = onFooterClick,
            onToggleClick = onToggleClick,
        )
    }
}

/** 卡片头部：头像 + 昵称 + 时间。 */
@Composable
private fun FeedCardHeader(
    data: FeedCardUIState,
    onUserClick: (String) -> Unit,
) {
    Row(
        modifier = Modifier.padding(
            start = FeedCardSpacing.cardHorizontal,
            top = FeedCardSpacing.cardHorizontal,
            end = FeedCardSpacing.cardHorizontal
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(id = data.avatarResId),
            contentDescription = null,
            modifier = Modifier
                .clip(CircleShape)
                .clickable { onUserClick(data.userId) }
                .size(FeedCardSpacing.avatarSize),
            contentScale = ContentScale.Crop
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .wrapContentHeight()
                .padding(start = FeedCardSpacing.cardItemGap, end = FeedCardSpacing.cardItemGap),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = data.displayName,
                color = MaterialTheme.colorScheme.onSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 1.4.em,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = data.date,
                color = MaterialTheme.colorScheme.onSecondary,
                fontSize = 12.sp,
                lineHeight = 1.4.em,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 卡片主体：标题 + 描述/正文 + 右侧封面。 */
@Composable
private fun FeedCardBody(
    data: FeedCardUIState,
    onItemClick: (String) -> Unit,
    onCoverClick: (String) -> Unit,
) {
    // 缓存 AnnotatedString：buildAnnotatedString 会在每次重组都重新分配一次
    val descText = remember(data.desc) { AnnotatedString(data.desc) }
    Row(
        modifier = Modifier.padding(
            start = FeedCardSpacing.cardHorizontal,
            end = FeedCardSpacing.cardHorizontal
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (data.desc.isNotBlank()) {
                Text(
                    text = data.title,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                EllipsisText(
                    text = descText,
                    color = MaterialTheme.colorScheme.onSecondary,
                    fontSize = 14.sp,
                    lineHeight = 1.4.em,
                    maxLines = 3,
                    // 点击正文跳转详情；点击「...展开/...收起」只切换展开态
                    onClick = { onItemClick(data.link) },
                    // 信息流里展开动画是纯开销：滚动时每个 item 都多一层动画层
                    animate = false,
                )
            } else {
                Text(
                    text = data.title,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (data.coverUrl.isNotBlank()) {
            // 内层 clickable 会先于卡片主体的 clickable 消费事件，
            // 因此点封面走 onCoverClick、点卡片其余区域仍走 onItemClick。
            AsyncImage(
                model = data.coverUrl,
                contentDescription = stringResource(R.string.common_cover),
                modifier = Modifier
                    .width(FeedCardSpacing.thumbnailWidth)
                    .padding(start = FeedCardSpacing.cardItemGap)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onCoverClick(data.coverUrl) },
                contentScale = ContentScale.Crop
            )
        }
    }
}

/** 卡片底部：角标 + 底部信息 + 选中切换按钮。 */
@Composable
private fun FeedCardFooter(
    data: FeedCardUIState,
    toggleResId: Int,
    onFooterClick: (String) -> Unit,
    onToggleClick: (String, Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.padding(
            start = FeedCardSpacing.cardHorizontal,
            end = FeedCardSpacing.cardHorizontal,
            bottom = FeedCardSpacing.cardHorizontal
        ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val footModifier = Modifier.wrapContentHeight()
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = FeedCardSpacing.cardFooterEndPadding)
        ) {
            data.footerBadges.forEach { badge ->
                Text(
                    text = "${badge.text}  ",
                    modifier = footModifier.clickable { onFooterClick(data.footerId) },
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontSize = 12.sp,
                    lineHeight = 1.4.em,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = data.footerText,
                modifier = footModifier.clickable { onFooterClick(data.footerId) },
                color = MaterialTheme.colorScheme.onTertiary,
                fontSize = 12.sp,
                lineHeight = 1.4.em,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Image(
            painter = painterResource(id = toggleResId),
            contentDescription = "",
            modifier = footModifier
                .height(FeedCardSpacing.buttonSmallHeight)
                .clickable { onToggleClick(data.id, !data.selected) })
    }
}

/**
 * FeedCard 专用尺寸令牌。
 *
 * 原 `core:designsystem` 的 `AppSpacing` 仅被本组件引用（其中 `tagCornerRadius` 无任何使用者），
 * 其余组件使用的是各自不同的 dp 值，因此不再作为全局令牌对外暴露。
 */
private object FeedCardSpacing {
    val cardHorizontal = 16.dp
    val cardItemGap = 10.dp
    val cardSmallGap = 5.dp
    val cardCornerRadius = 5.dp
    val avatarSize = 30.dp
    val buttonSmallHeight = 20.dp
    val thumbnailWidth = 60.dp
    val cardFooterEndPadding = 15.dp
}

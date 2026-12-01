package com.example.fragmject.feature.user.ui.rank

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.fragmject.feature.user.impl.R
import com.example.fragmject.core.ui.utils.AvatarUtils
import com.example.fragmject.core.designsystem.AppTheme
import com.example.fragmject.core.navigation.contract.LocalNavigators
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.ui.components.ContentStateBox
import com.example.fragmject.core.ui.components.contentPhase
import com.example.fragmject.core.ui.components.PagingSwipeRefreshBox
import com.example.fragmject.core.designsystem.AppColors
import com.example.fragmject.core.designsystem.NAV_TRANSITION_DURATION_MS
import com.example.fragmject.core.ui.components.TitleBar
import androidx.compose.ui.res.stringResource

@Composable
fun RankScreen(
    viewModel: RankViewModel = hiltViewModel(),
) {
    val articleNavigator = LocalNavigators.current.article
    val userNavigator = LocalNavigators.current.user
    val onNavigateUp = LocalOnNavigateUp.current
    val pagingItems = viewModel.pagingFlow.collectAsLazyPagingItems()
    Scaffold(
        topBar = {
            TitleBar(
                title = stringResource(R.string.user_rank_title),
                onNavigateUp = onNavigateUp,
                actions = {
                    IconButton(
                        modifier = Modifier.height(45.dp),
                        onClick = { articleNavigator.openArticle("https://www.wanandroid.com/blog/show/2653") }
                    ) {
                        Icon(
                            painter = painterResource(R.mipmap.ic_rule),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            )
        },
    ) { innerPadding ->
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
                key = { it.userId },
            ) { item ->
                Row(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = AvatarUtils.avatarResId(item.userId)),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { userNavigator.openUserProfile(item.userId) }
                                .size(30.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = item.username,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSecondary,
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
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun RankScreenPreview() {
    AppTheme { RankScreen() }
}

package com.miaowmiaow.feature.user.nav

import androidx.compose.runtime.key
import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.core.navigation.runtime.NavContentRegistry
import com.miaowmiaow.feature.user.BrowseHistoryNavKey
import com.miaowmiaow.feature.user.MyCoinNavKey
import com.miaowmiaow.feature.user.PetSettingNavKey
import com.miaowmiaow.feature.user.RankNavKey
import com.miaowmiaow.feature.user.SettingNavKey
import com.miaowmiaow.feature.user.UserNavKey
import com.miaowmiaow.feature.user.WebSettingNavKey
import com.miaowmiaow.feature.user.ui.history.BrowseHistoryScreen
import com.miaowmiaow.feature.user.ui.mycoin.MyCoinScreen
import com.miaowmiaow.feature.user.ui.pet.PetSettingScreen
import com.miaowmiaow.feature.user.ui.rank.RankScreen
import com.miaowmiaow.feature.user.ui.setting.SettingScreen
import com.miaowmiaow.feature.user.ui.user.UserScreen
import com.miaowmiaow.feature.user.ui.websetting.WebSettingScreen

/**
 * User Feature 导航内容贡献者：注册本域 NavKey → 渲染器映射。
 */
object UserNavContentContributor : NavContentContributor {
    override fun contribute(registry: NavContentRegistry) {
        registry.register<BrowseHistoryNavKey> {
            BrowseHistoryScreen()
        }
        registry.register<MyCoinNavKey> {
            MyCoinScreen()
        }
        registry.register<RankNavKey> {
            RankScreen()
        }
        registry.register<SettingNavKey> {
            SettingScreen()
        }
        registry.register<PetSettingNavKey> {
            PetSettingScreen()
        }
        registry.register<WebSettingNavKey> {
            WebSettingScreen()
        }
        registry.register<UserNavKey> { navKey ->
            key(navKey.userId) {
                UserScreen(userId = navKey.userId)
            }
        }
    }
}

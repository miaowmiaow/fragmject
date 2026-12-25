package com.miaowmiaow.app.navigation

import com.miaowmiaow.core.navigation.contract.ArticleNavigator
import com.miaowmiaow.core.navigation.contract.AuthAttemptToken
import com.miaowmiaow.core.navigation.contract.AuthNavigator
import com.miaowmiaow.core.navigation.contract.CalendarNavigator
import com.miaowmiaow.core.navigation.contract.AuthenticatorExportMode
import com.miaowmiaow.core.navigation.contract.AuthenticatorNavigator
import com.miaowmiaow.core.navigation.contract.CollectionNavigator
import com.miaowmiaow.core.navigation.contract.DemoNavigator
import com.miaowmiaow.core.navigation.contract.DiagnosticsNavigator
import com.miaowmiaow.core.navigation.contract.HomeNavigator
import com.miaowmiaow.core.navigation.contract.PictureNavigator
import com.miaowmiaow.core.navigation.contract.SearchNavigator
import com.miaowmiaow.core.navigation.contract.UserNavigator
import com.miaowmiaow.feature.article.ArticleWebNavKey
import com.miaowmiaow.feature.auth.LoginNavKey
import com.miaowmiaow.feature.calendar.CalendarNavKey
import com.miaowmiaow.feature.otp.AuthenticatorAddNavKey
import com.miaowmiaow.feature.otp.AuthenticatorExportQrNavKey
import com.miaowmiaow.feature.otp.AuthenticatorNavKey
import com.miaowmiaow.feature.otp.AuthenticatorTransferNavKey
import com.miaowmiaow.feature.auth.RegisterNavKey
import com.miaowmiaow.feature.collection.MyCollectNavKey
import com.miaowmiaow.feature.collection.MyShareNavKey
import com.miaowmiaow.feature.collection.ShareArticleNavKey
import com.miaowmiaow.feature.demo.DemoNavKey
import com.miaowmiaow.feature.home.MainNavKey
import com.miaowmiaow.feature.home.SystemNavKey
import com.miaowmiaow.feature.picture.PictureEditorNavKey
import com.miaowmiaow.feature.picture.PicturePreviewNavKey
import com.miaowmiaow.feature.picture.PictureSelectorNavKey
import com.miaowmiaow.feature.search.SearchNavKey
import com.miaowmiaow.feature.user.BrowseHistoryNavKey
import com.miaowmiaow.feature.user.MyCoinNavKey
import com.miaowmiaow.feature.diagnostics.DiagnosticsNavKey
import com.miaowmiaow.feature.user.PetSettingNavKey
import com.miaowmiaow.feature.user.WebSettingNavKey
import com.miaowmiaow.feature.user.RankNavKey
import com.miaowmiaow.feature.user.SettingNavKey
import com.miaowmiaow.feature.user.UserNavKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 语义导航契约的 app 组合根实现。
 *
 * 这里是全项目唯一把「跨域语义动作」映射为「具体 feature NavKey」的位置。
 * 业务 Feature 只依赖 [com.miaowmiaow.core.navigation.contract] 下的接口，
 * 不感知任何目标 NavKey，从而消除横向路由耦合。
 */

@Singleton
class AppArticleNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : ArticleNavigator {
    override fun openArticle(url: String) = dispatcher.navigate(ArticleWebNavKey(url))
}

@Singleton
class AppUserNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : UserNavigator {
    override fun openUserProfile(userId: String) = dispatcher.navigate(UserNavKey(userId))
    override fun openSetting() = dispatcher.navigate(SettingNavKey)
    override fun openPetSetting() = dispatcher.navigate(PetSettingNavKey)
    override fun openWebSetting() = dispatcher.navigate(WebSettingNavKey)
    override fun openMyCoin() = dispatcher.navigate(MyCoinNavKey)
    override fun openBrowseHistory() = dispatcher.navigate(BrowseHistoryNavKey)
    override fun openRank() = dispatcher.navigate(RankNavKey)
}

@Singleton
class AppAuthNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : AuthNavigator {
    override fun openLogin() = dispatcher.navigate(LoginNavKey)
    override fun openRegister() = dispatcher.navigate(RegisterNavKey)
    override fun onAuthSuccess(attempt: AuthAttemptToken, commitId: Long) =
        dispatcher.onAuthSuccess(attempt, commitId)
}

@Singleton
class AppCollectionNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : CollectionNavigator {
    override fun openMyCollect() = dispatcher.navigate(MyCollectNavKey)
    override fun openMyShare() = dispatcher.navigate(MyShareNavKey)
    override fun openShareArticle() = dispatcher.navigate(ShareArticleNavKey)
}

@Singleton
class AppSearchNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : SearchNavigator {
    override fun openSearch(key: String) = dispatcher.navigate(SearchNavKey(key))
}

@Singleton
class AppDemoNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : DemoNavigator {
    override fun openDemo() = dispatcher.navigate(DemoNavKey)
}

@Singleton
class AppPictureNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : PictureNavigator {
    private val _selectedUris = MutableStateFlow<List<String>>(emptyList())
    override val selectedUris: StateFlow<List<String>> = _selectedUris.asStateFlow()

    override fun openPictureSelector() {
        // 进入选图流程先清空上一次结果：系统返回不会经过选择器的 onDismiss 回调
        clearSelection()
        dispatcher.navigate(PictureSelectorNavKey)
    }

    override fun onPictureSelected(uris: List<String>) {
        _selectedUris.value = uris
    }

    override fun clearSelection() {
        _selectedUris.value = emptyList()
    }

    override fun openPicturePreview(uris: List<String>) =
        dispatcher.navigate(PicturePreviewNavKey(uris = uris, selectable = false))

    override fun openPicturePreviewForSelection(uris: List<String>) =
        dispatcher.navigate(PicturePreviewNavKey(uris = uris, selectable = true))

    override fun openPictureEditor(uriString: String) =
        dispatcher.navigate(PictureEditorNavKey(uriString))
}

@Singleton
class AppHomeNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : HomeNavigator {
    override fun openMain() = dispatcher.popBackStack(MainNavKey)
    override fun openSystemTree(cid: String) = dispatcher.navigate(SystemNavKey(cid))
}

@Singleton
class AppAuthenticatorNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : AuthenticatorNavigator {
    override fun openAuthenticator() = dispatcher.navigate(AuthenticatorNavKey)
    override fun openAuthenticatorAdd() = dispatcher.navigate(AuthenticatorAddNavKey)
    override fun openAuthenticatorTransfer() = dispatcher.navigate(AuthenticatorTransferNavKey)
    override fun openAuthenticatorExportQr(ids: List<Long>, mode: AuthenticatorExportMode) =
        dispatcher.navigate(
            AuthenticatorExportQrNavKey(ids = ids, batch = mode == AuthenticatorExportMode.BATCH),
        )
}
@Singleton
class AppDiagnosticsNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : DiagnosticsNavigator {
    override fun openDiagnostics() = dispatcher.navigate(DiagnosticsNavKey)
}

@Singleton
class AppCalendarNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : CalendarNavigator {
    override fun openCalendar() = dispatcher.navigate(CalendarNavKey)
}

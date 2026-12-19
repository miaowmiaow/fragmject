package com.example.fragmject.app.navigation

import com.example.fragmject.core.navigation.contract.ArticleNavigator
import com.example.fragmject.core.navigation.contract.AuthNavigator
import com.example.fragmject.core.navigation.contract.AuthenticatorExportMode
import com.example.fragmject.core.navigation.contract.AuthenticatorNavigator
import com.example.fragmject.core.navigation.contract.CollectionNavigator
import com.example.fragmject.core.navigation.contract.DemoNavigator
import com.example.fragmject.core.navigation.contract.HomeNavigator
import com.example.fragmject.core.navigation.contract.PictureNavigator
import com.example.fragmject.core.navigation.contract.SearchNavigator
import com.example.fragmject.core.navigation.contract.UserNavigator
import com.example.fragmject.feature.article.WebNavKey
import com.example.fragmject.feature.auth.LoginNavKey
import com.example.fragmject.feature.authenticator.AuthenticatorAddNavKey
import com.example.fragmject.feature.authenticator.AuthenticatorExportQrNavKey
import com.example.fragmject.feature.authenticator.AuthenticatorNavKey
import com.example.fragmject.feature.authenticator.AuthenticatorTransferNavKey
import com.example.fragmject.feature.auth.RegisterNavKey
import com.example.fragmject.feature.collection.MyCollectNavKey
import com.example.fragmject.feature.collection.MyShareNavKey
import com.example.fragmject.feature.collection.ShareArticleNavKey
import com.example.fragmject.feature.demo.DemoNavKey
import com.example.fragmject.feature.home.MainNavKey
import com.example.fragmject.feature.home.SystemNavKey
import com.example.fragmject.feature.picture.PictureEditorNavKey
import com.example.fragmject.feature.picture.PicturePreviewNavKey
import com.example.fragmject.feature.picture.PictureSelectorNavKey
import com.example.fragmject.feature.search.SearchNavKey
import com.example.fragmject.feature.user.BrowseHistoryNavKey
import com.example.fragmject.feature.user.MyCoinNavKey
import com.example.fragmject.feature.user.PetSettingNavKey
import com.example.fragmject.feature.user.WebSettingNavKey
import com.example.fragmject.feature.user.RankNavKey
import com.example.fragmject.feature.user.SettingNavKey
import com.example.fragmject.feature.user.UserNavKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 语义导航契约的 app 组合根实现。
 *
 * 这里是全项目唯一把「跨域语义动作」映射为「具体 feature NavKey」的位置。
 * 业务 Feature 只依赖 [com.example.fragmject.core.navigation.contract] 下的接口，
 * 不感知任何目标 NavKey，从而消除横向路由耦合。
 */

@Singleton
class AppArticleNavigator @Inject constructor(
    private val dispatcher: NavigationDispatcher,
) : ArticleNavigator {
    override fun openArticle(url: String) = dispatcher.navigate(WebNavKey(url))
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
    override fun onAuthSuccess() = dispatcher.onAuthSuccess()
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
package com.example.fragmject.app.navigation

import androidx.navigation3.runtime.NavKey
import com.example.fragmject.core.navigation.contract.AuthenticatorExportMode
import com.example.fragmject.feature.article.WebNavKey
import com.example.fragmject.feature.authenticator.AuthenticatorAddNavKey
import com.example.fragmject.feature.authenticator.AuthenticatorExportQrNavKey
import com.example.fragmject.feature.authenticator.AuthenticatorNavKey
import com.example.fragmject.feature.authenticator.AuthenticatorTransferNavKey
import com.example.fragmject.feature.auth.LoginNavKey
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
import com.example.fragmject.feature.user.RankNavKey
import com.example.fragmject.feature.user.SettingNavKey
import com.example.fragmject.feature.user.UserNavKey
import com.example.fragmject.feature.user.WebSettingNavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigatorsTest {

    @Test
    fun `navigators translate semantic actions into nav keys`() {
        val events = mutableListOf<NavKey>()
        val authEvents = mutableListOf<String>()
        val dispatcher = NavigationDispatcher()
        dispatcher.bind(
            navigate = { events += it },
            navigateUp = { authEvents += "up" },
            popBackStack = { events += it },
            onAuthSuccess = { authEvents += "auth" },
        )

        AppArticleNavigator(dispatcher).openArticle("https://a.com")
        AppUserNavigator(dispatcher).apply {
            openUserProfile("u1")
            openSetting()
            openPetSetting()
            openWebSetting()
            openMyCoin()
            openBrowseHistory()
            openRank()
        }
        AppAuthNavigator(dispatcher).apply {
            openLogin()
            openRegister()
            onAuthSuccess()
        }
        AppCollectionNavigator(dispatcher).apply {
            openMyCollect()
            openMyShare()
            openShareArticle()
        }
        AppSearchNavigator(dispatcher).openSearch("kotlin")
        AppDemoNavigator(dispatcher).openDemo()
        AppPictureNavigator(dispatcher).apply {
            openPictureSelector()
            openPicturePreview(listOf("u1"))
            openPicturePreviewForSelection(listOf("u2"))
            openPictureEditor("content://img/1")
            onPictureSelected(listOf("a", "b"))
        }
        AppHomeNavigator(dispatcher).apply {
            openMain()
            openSystemTree("cid")
        }
        AppAuthenticatorNavigator(dispatcher).apply {
            openAuthenticator()
            openAuthenticatorAdd()
            openAuthenticatorTransfer()
            openAuthenticatorExportQr(listOf(1L, 2L), AuthenticatorExportMode.SINGLE)
            openAuthenticatorExportQr(listOf(3L), AuthenticatorExportMode.BATCH)
        }

        assertTrue(events.contains(WebNavKey("https://a.com")))
        assertTrue(events.contains(UserNavKey("u1")))
        assertTrue(events.contains(SettingNavKey))
        assertTrue(events.contains(PetSettingNavKey))
        assertTrue(events.contains(WebSettingNavKey))
        assertTrue(events.contains(MyCoinNavKey))
        assertTrue(events.contains(BrowseHistoryNavKey))
        assertTrue(events.contains(RankNavKey))
        assertTrue(events.contains(LoginNavKey))
        assertTrue(events.contains(RegisterNavKey))
        assertTrue(events.contains(MyCollectNavKey))
        assertTrue(events.contains(MyShareNavKey))
        assertTrue(events.contains(ShareArticleNavKey))
        assertTrue(events.contains(SearchNavKey("kotlin")))
        assertTrue(events.contains(DemoNavKey))
        assertTrue(events.contains(PictureSelectorNavKey))
        assertTrue(events.contains(PicturePreviewNavKey(listOf("u1"), selectable = false)))
        assertTrue(events.contains(PicturePreviewNavKey(listOf("u2"), selectable = true)))
        assertTrue(events.contains(PictureEditorNavKey("content://img/1")))
        assertTrue(events.contains(MainNavKey))
        assertTrue(events.contains(SystemNavKey("cid")))
        assertTrue(events.contains(AuthenticatorNavKey))
        assertTrue(events.contains(AuthenticatorAddNavKey))
        assertTrue(events.contains(AuthenticatorTransferNavKey))
        assertTrue(events.contains(AuthenticatorExportQrNavKey(listOf(1L, 2L), batch = false)))
        assertTrue(events.contains(AuthenticatorExportQrNavKey(listOf(3L), batch = true)))
        assertEquals(listOf("auth"), authEvents)
    }

    @Test
    fun `picture navigator keeps selected uris state`() {
        val navigator = AppPictureNavigator(NavigationDispatcher())

        assertTrue(navigator.selectedUris.value.isEmpty())
        navigator.onPictureSelected(listOf("a", "b"))
        assertEquals(listOf("a", "b"), navigator.selectedUris.value)
        navigator.clearSelection()
        assertTrue(navigator.selectedUris.value.isEmpty())
    }

    @Test
    fun `open picture selector clears previous selection before navigating`() {
        val events = mutableListOf<NavKey>()
        val dispatcher = NavigationDispatcher().apply {
            bind(
                navigate = { events += it },
                navigateUp = {},
                popBackStack = {},
                onAuthSuccess = {},
            )
        }
        val navigator = AppPictureNavigator(dispatcher)
        navigator.onPictureSelected(listOf("a", "b"))

        navigator.openPictureSelector()

        assertTrue(navigator.selectedUris.value.isEmpty())
        assertEquals(listOf<NavKey>(PictureSelectorNavKey), events)
    }

    @Test
    fun `pure picture preview does not clear previous selection`() {
        val dispatcher = NavigationDispatcher().apply {
            bind(
                navigate = {},
                navigateUp = {},
                popBackStack = {},
                onAuthSuccess = {},
            )
        }
        val navigator = AppPictureNavigator(dispatcher)
        navigator.onPictureSelected(listOf("a", "b"))

        navigator.openPicturePreview(listOf("https://example.com/a.jpg"))

        assertEquals(listOf("a", "b"), navigator.selectedUris.value)
    }
}

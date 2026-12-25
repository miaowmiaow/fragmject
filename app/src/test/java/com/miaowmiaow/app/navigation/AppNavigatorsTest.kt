package com.miaowmiaow.app.navigation

import androidx.navigation3.runtime.NavKey
import com.miaowmiaow.core.navigation.contract.AuthEntryToken
import com.miaowmiaow.core.navigation.contract.AuthenticatorExportMode
import com.miaowmiaow.feature.article.ArticleWebNavKey
import com.miaowmiaow.feature.calendar.CalendarNavKey
import com.miaowmiaow.feature.otp.AuthenticatorAddNavKey
import com.miaowmiaow.feature.otp.AuthenticatorExportQrNavKey
import com.miaowmiaow.feature.otp.AuthenticatorNavKey
import com.miaowmiaow.feature.otp.AuthenticatorTransferNavKey
import com.miaowmiaow.feature.auth.LoginNavKey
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
import com.miaowmiaow.feature.diagnostics.DiagnosticsNavKey
import com.miaowmiaow.feature.user.MyCoinNavKey
import com.miaowmiaow.feature.user.PetSettingNavKey
import com.miaowmiaow.feature.user.RankNavKey
import com.miaowmiaow.feature.user.SettingNavKey
import com.miaowmiaow.feature.user.UserNavKey
import com.miaowmiaow.feature.user.WebSettingNavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigatorsTest {

    @Test
    fun `navigators translate semantic actions into nav keys`() {
        val events = mutableListOf<NavKey>()
        val authEvents = mutableListOf<String>()
        val dispatcher = NavigationDispatcher().apply { assertMainThread = {} }
        dispatcher.bind(
            navigate = { events += it },
            navigateUp = { authEvents += "up" },
            popBackStack = { events += it },
            onAuthSuccess = { _, id -> authEvents += "auth:$id" },
        )

        AppArticleNavigator(dispatcher).openArticle("https://a.com")
        AppCalendarNavigator(dispatcher).openCalendar()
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
            onAuthSuccess(AuthEntryToken().beginAttempt(), 7L)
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
        AppDiagnosticsNavigator(dispatcher).openDiagnostics()
        AppAuthenticatorNavigator(dispatcher).apply {
            openAuthenticator()
            openAuthenticatorAdd()
            openAuthenticatorTransfer()
            openAuthenticatorExportQr(listOf(1L, 2L), AuthenticatorExportMode.SINGLE)
            openAuthenticatorExportQr(listOf(3L), AuthenticatorExportMode.BATCH)
        }

        assertTrue(events.contains(ArticleWebNavKey("https://a.com")))
        assertTrue(events.contains(CalendarNavKey))
        assertTrue(events.contains(UserNavKey("u1")))
        assertTrue(events.contains(SettingNavKey))
        assertTrue(events.contains(PetSettingNavKey))
        assertTrue(events.contains(WebSettingNavKey))
        assertTrue(events.contains(DiagnosticsNavKey))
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
        assertEquals(listOf("auth:7"), authEvents)
    }

    @Test
    fun `picture navigator keeps selected uris state`() {
        val navigator = AppPictureNavigator(NavigationDispatcher().apply { assertMainThread = {} })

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
            assertMainThread = {}
            bind(
                navigate = { events += it },
                navigateUp = {},
                popBackStack = {},
                onAuthSuccess = { _, _ -> },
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
            assertMainThread = {}
            bind(
                navigate = {},
                navigateUp = {},
                popBackStack = {},
                onAuthSuccess = { _, _ -> },
            )
        }
        val navigator = AppPictureNavigator(dispatcher)
        navigator.onPictureSelected(listOf("a", "b"))

        navigator.openPicturePreview(listOf("https://example.com/a.jpg"))

        assertEquals(listOf("a", "b"), navigator.selectedUris.value)
    }
}

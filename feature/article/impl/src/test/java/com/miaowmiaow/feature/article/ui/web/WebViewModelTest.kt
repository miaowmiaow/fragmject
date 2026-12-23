package com.miaowmiaow.feature.article.ui.web

import com.miaowmiaow.core.testing.FakeHistoryRepository
import com.miaowmiaow.core.domain.repository.MediaRepository
import com.miaowmiaow.core.domain.result.MediaSaveResult
import com.miaowmiaow.core.domain.system.WebLinkOpenSettings
import com.miaowmiaow.core.model.History
import com.miaowmiaow.core.testing.MainDispatcherRule
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * [WebViewModel] 测试：书签状态、书签切换与图片保存的路径分流。
 *
 * 图片保存的分流是本类最容易被改坏的地方：http(s) 走下载保存，base64 走解码保存，
 * 空 extra 直接发失败事件且不得触碰仓储。
 */
class WebViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `init - bookmark reflects history matching current url`() = runTest {
        val historyRepo = FakeHistoryRepository(
            bookmarks = flowOf(listOf(History(id = 1, key = "bookmark", value = "标题", url = "https://a.com"))),
        )
        val viewModel = WebViewModel(historyRepo, FakeMediaRepository(), FakeWebLinkOpenSettings())

        viewModel.init("https://a.com")

        assertEquals("标题", viewModel.bookmark.value?.value)
    }

    @Test
    fun `init - bookmark stays null for a different url`() = runTest {
        val historyRepo = FakeHistoryRepository(
            bookmarks = flowOf(listOf(History(id = 1, key = "bookmark", value = "标题", url = "https://a.com"))),
        )
        val viewModel = WebViewModel(historyRepo, FakeMediaRepository(), FakeWebLinkOpenSettings())

        viewModel.init("https://b.com")

        assertNull(viewModel.bookmark.value)
    }

    @Test
    fun `toggle bookmark - creates bookmark when absent`() = runTest {
        val historyRepo = FakeHistoryRepository()
        val viewModel = WebViewModel(historyRepo, FakeMediaRepository(), FakeWebLinkOpenSettings())
        viewModel.init("https://a.com")

        viewModel.toggleBookmark("标题", "https://a.com")

        assertEquals(listOf("标题" to "https://a.com"), historyRepo.setBookmarks)
        assertTrue(historyRepo.deleted.isEmpty())
    }

    @Test
    fun `toggle bookmark - deletes bookmark when present`() = runTest {
        val existing = History(id = 1, key = "bookmark", value = "标题", url = "https://a.com")
        val historyRepo = FakeHistoryRepository(bookmarks = flowOf(listOf(existing)))
        val viewModel = WebViewModel(historyRepo, FakeMediaRepository(), FakeWebLinkOpenSettings())
        viewModel.init("https://a.com")

        viewModel.toggleBookmark("标题", "https://a.com")

        assertEquals(listOf(existing), historyRepo.deleted)
        assertTrue(historyRepo.setBookmarks.isEmpty())
    }

    @Test
    fun `record browse visit - delegates to history repository`() = runTest {
        val historyRepo = FakeHistoryRepository()
        val viewModel = WebViewModel(historyRepo, FakeMediaRepository(), FakeWebLinkOpenSettings())

        viewModel.recordBrowseVisit("标题", "https://a.com")

        assertEquals(listOf("标题" to "https://a.com"), historyRepo.visits)
    }

    @Test
    fun `record browse visit - duplicate title and url is written once`() = runTest {
        val historyRepo = FakeHistoryRepository()
        val viewModel = WebViewModel(historyRepo, FakeMediaRepository(), FakeWebLinkOpenSettings())

        viewModel.recordBrowseVisit("标题", "https://a.com")
        viewModel.recordBrowseVisit("标题", "https://a.com")

        assertEquals(1, historyRepo.visits.size)
    }

    @Test
    fun `save image with null extra - emits failure without touching repository`() = runTest {
        val mediaRepo = FakeMediaRepository()
        val viewModel = WebViewModel(FakeHistoryRepository(), mediaRepo, FakeWebLinkOpenSettings())

        viewModel.saveImage(null)

        assertEquals(WebUiEffect.ImageSaveFinished(false), viewModel.effects.first())
        assertTrue(mediaRepo.urlSaves.isEmpty())
        assertTrue(mediaRepo.base64Saves.isEmpty())
    }

    @Test
    fun `save image with http url - goes through url save`() = runTest {
        val mediaRepo = FakeMediaRepository()
        val viewModel = WebViewModel(FakeHistoryRepository(), mediaRepo, FakeWebLinkOpenSettings())

        viewModel.saveImage("https://img.example.com/a.png")

        assertEquals(WebUiEffect.ImageSaveFinished(true), viewModel.effects.first())
        assertEquals(listOf("https://img.example.com/a.png"), mediaRepo.urlSaves)
        assertTrue(mediaRepo.base64Saves.isEmpty())
    }

    @Test
    fun `save image with base64 - goes through base64 save`() = runTest {
        val mediaRepo = FakeMediaRepository()
        val viewModel = WebViewModel(FakeHistoryRepository(), mediaRepo, FakeWebLinkOpenSettings())
        val base64 = "iVBORw0KGgoAAAANSUhEUg=="

        viewModel.saveImage(base64)

        assertEquals(WebUiEffect.ImageSaveFinished(true), viewModel.effects.first())
        assertEquals(listOf(base64), mediaRepo.base64Saves)
        assertTrue(mediaRepo.urlSaves.isEmpty())
    }
}
private class FakeMediaRepository : MediaRepository {

    val urlSaves = mutableListOf<String>()
    val base64Saves = mutableListOf<String>()

    override suspend fun saveImageToAlbum(url: String): MediaSaveResult {
        urlSaves += url
        return MediaSaveResult(success = true)
    }

    override suspend fun saveImageToAlbum(imageBytes: ByteArray): MediaSaveResult =
        MediaSaveResult(success = true)

    override suspend fun saveImageFileToAlbum(filePath: String): MediaSaveResult =
        MediaSaveResult(success = true)

    override suspend fun saveBase64ImageToAlbum(base64: String): MediaSaveResult {
        base64Saves += base64
        return MediaSaveResult(success = true)
    }

    override suspend fun saveVideoToAlbum(filePath: String): MediaSaveResult =
        error("unexpected call in WebViewModelTest")

    override suspend fun notifyMediaAdded(filePath: String): MediaSaveResult =
        error("unexpected call in WebViewModelTest")

    override suspend fun createImageUri(): String = error("unexpected call in WebViewModelTest")

    override suspend fun finishImageUri(uri: String): Boolean = true

    override suspend fun deleteImageUri(uri: String): Boolean = true
}

private class FakeWebLinkOpenSettings : WebLinkOpenSettings {
    private val state = MutableStateFlow(true)
    override val openInNewPage: StateFlow<Boolean> = state

    override fun setOpenInNewPage(value: Boolean) {
        state.value = value
    }
}

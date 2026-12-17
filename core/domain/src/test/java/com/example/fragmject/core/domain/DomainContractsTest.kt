package com.example.fragmject.core.domain

import com.example.fragmject.core.domain.repository.AlbumGroup
import com.example.fragmject.core.domain.repository.AlbumImage
import com.example.fragmject.core.domain.repository.AlbumRepository
import com.example.fragmject.core.domain.repository.DownloadRepository
import com.example.fragmject.core.domain.repository.DownloadResource
import com.example.fragmject.core.domain.repository.PictureSelectionRepository
import com.example.fragmject.core.domain.result.DomainResult
import com.example.fragmject.core.domain.result.MediaSaveResult
import com.example.fragmject.core.domain.result.SimpleResult
import com.example.fragmject.core.domain.result.getOrNull
import com.example.fragmject.core.domain.session.CookieStore
import com.example.fragmject.core.domain.session.SessionCacheCleaner
import com.example.fragmject.core.domain.session.SessionExpiryNotifier
import com.example.fragmject.core.domain.session.SessionHosts
import com.example.fragmject.core.domain.text.FontScale
import com.example.fragmject.core.domain.usecase.AuthSessionCoordinator
import com.example.fragmject.core.domain.usecase.LogoutResult
import com.example.fragmject.core.domain.usecase.LogoutUseCase
import com.example.fragmject.core.testing.FakeAuthGateway
import com.example.fragmject.core.testing.FakeCookieStore
import com.example.fragmject.core.testing.FakeUserRepository
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 领域层契约与边角分支：会话清理/失效通知、默认端口实现、结果类型与用例。
 */
class DomainContractsTest {

    @Test
    fun `session expiry notifier emits to active collector`() = runBlocking {
        val notifier = SessionExpiryNotifier()
        val received = mutableListOf<Unit>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            notifier.expired.take(1).toList(received)
        }

        notifier.notifyExpired()
        job.join()

        assertEquals(1, received.size)
    }

    @Test
    fun `noop cache cleaner and default cookie store batch write work`() = runBlocking {
        SessionCacheCleaner.NoOp.clearSessionCaches()

        val written = mutableListOf<String>()
        val store = object : CookieStore {
            override fun getCookie(url: String): String? = null
            override fun setCookie(url: String, value: String) {
                written += value
            }
            override fun flush() = Unit
            override suspend fun clearSession() = Unit
        }

        store.setCookies("https://example.com/", listOf("a=1", "b=2"))

        assertEquals(listOf("a=1", "b=2"), written)
    }

    @Test
    fun `session hosts reject invalid base urls and normalise valid ones`() {
        assertTrue(SessionHosts.fromBaseUrl("not a url").hosts.isEmpty())
        assertTrue(SessionHosts.fromBaseUrl("http:///path").hosts.isEmpty())

        val hosts = SessionHosts.fromBaseUrl("http://WWW.Example.com/")
        assertEquals(listOf("www.example.com", "example.com"), hosts.hosts)
        assertEquals(listOf("http://www.example.com/", "http://example.com/"), hosts.cookieUrls)
    }

    @Test
    fun `font scale clamps bounds and converts multiplier`() {
        assertEquals(13f, FontScale.clampBodySp(1f))
        assertEquals(20f, FontScale.clampBodySp(40f))
        assertEquals(15f, FontScale.clampBodySp(15f))
        assertEquals(1f, FontScale.bodyFontScale(14f), 0.0001f)
        assertEquals(20f / 14f, FontScale.bodyFontScale(28f), 0.0001f)
        assertEquals(13f / 14f, FontScale.bodyFontScale(1f), 0.0001f)
    }

    @Test
    fun `result types expose defaults and helpers`() {
        assertEquals(MediaSaveResult(false), MediaSaveResult(success = false))
        assertEquals("p", MediaSaveResult(true, path = "p").path)
        assertEquals(SimpleResult(false), SimpleResult(success = false))

        val success: DomainResult<Int> = DomainResult.Success(7)
        val failure: DomainResult<Int> = DomainResult.Failure(DomainResult.ERROR_UNAUTHENTICATED, "需要登录")
        assertEquals(7, success.getOrNull())
        assertNull(failure.getOrNull())
        assertTrue((failure as DomainResult.Failure).isUnauthenticated)
        assertFalse(DomainResult.Failure(DomainResult.ERROR_UNKNOWN, "x").isUnauthenticated)
        assertEquals(
            listOf(AuthStatus.UNKNOWN, AuthStatus.LOGGED_IN, AuthStatus.LOGGED_OUT),
            AuthStatus.entries,
        )
    }

    @Test
    fun `download repository default arguments delegate to download`() = runBlocking {
        val calls = mutableListOf<Triple<String, String, String>>()
        val repository: DownloadRepository = object : DownloadRepository {
            override suspend fun download(
                url: String,
                savePath: String,
                fileName: String,
                headers: Map<String, String>,
            ): SimpleResult {
                calls += Triple(url, savePath, fileName)
                return SimpleResult(true, "ok")
            }
        }

        val first = repository.download("u", "p", "f")
        val resource = repository.downloadResource("u2", "p2", "f2")

        assertEquals(SimpleResult(true, "ok"), first)
        assertEquals(SimpleResult(true, "ok"), resource.result)
        assertTrue(resource.responseHeaders.isEmpty())
        assertEquals(DownloadResource(SimpleResult(true)).responseHeaders, emptyMap<String, String>())
        assertEquals(2, calls.size)
        assertEquals("u2", calls[1].first)
    }

    @Test
    fun `repository models can be constructed with captured types`() {
        val image = AlbumImage("n", "u", 10, 20, "image/jpeg")
        val group = AlbumGroup("all", "所有照片", image.uri, 1)
        val pending = PictureSelectionRepository.PendingCapture("u", PictureSelectionRepository.CaptureDisposition.PUBLISH)
        assertEquals("all", group.id)
        assertEquals("u", pending.uri)
        assertEquals(3, PictureSelectionRepository.CaptureDisposition.entries.size)
        assertEquals(AlbumRepository.ALL_PHOTOS_ID, "all")
    }

    @Test
    fun `logout use case delegates to collaborators`() = runBlocking {
        val gateway = FakeAuthGateway()
        val cookies = FakeCookieStore()
        val users = FakeUserRepository()
        val useCase = LogoutUseCase(gateway, AuthSessionCoordinator(cookies, users))

        assertEquals(LogoutResult.COMPLETE, useCase())
        assertEquals(1, gateway.logoutCalls)
        assertEquals(1, cookies.clearCalls)
        assertEquals(1, users.clearCalls)
    }

    @Test
    fun `cookie snapshot cancellation propagates unchanged`() = runBlocking {
        val cancellation = CancellationException("cancelled")
        val cookies = FakeCookieStore().apply { readFailure = cancellation }
        val coordinator = AuthSessionCoordinator(cookies, FakeUserRepository())

        try {
            coordinator.authenticate { error("exchange must not run") }
            fail("Cancellation must propagate")
        } catch (actual: CancellationException) {
            assertEquals(cancellation.message, actual.message)
        }
    }

    @Test
    fun `cookie snapshot read failure during rollback treats session as changed`() = runBlocking {
        val reads = AtomicInteger(0)
        val cookies = object : CookieStore {
            override fun getCookie(url: String): String? {
                if (reads.incrementAndGet() == 1) return "session=a"
                throw IllegalStateException("cookie read failed")
            }
            override fun setCookie(url: String, value: String) = Unit
            override fun flush() = Unit
            override suspend fun clearSession() = Unit
        }
        val users = FakeUserRepository()
        val coordinator = AuthSessionCoordinator(
            cookies = cookies,
            users = users,
            sessionHosts = SessionHosts(listOf("example.com"), listOf("https://example.com/")),
        )

        val result = coordinator.authenticate { com.example.fragmject.core.domain.result.AuthExchange.Failure("失败") }

        assertTrue(result is com.example.fragmject.core.domain.result.AuthResult.Error)
        assertEquals("失败", (result as com.example.fragmject.core.domain.result.AuthResult.Error).message)
        assertEquals(1, users.clearCalls)
    }

}

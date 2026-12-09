package com.example.fragmject.core.image.editor

import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 保存编排契约：runner 只负责串行化与状态，保存动作由调用方提供。
 *
 * 因为不接收 `produce: () -> Bitmap?` 作为主入口，这些用例可以在 JVM 上完整覆盖
 * 成功 / 失败 / 异常 / 取消 / 重复点击，无需构造 `Bitmap`。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImageEditorSaveRunnerTest {

    @Test
    fun `save success delivers the result and resets isSaving`() = runTest {
        val runner = ImageEditorSaveRunner(NoopEngine(), this)
        var delivered: SaveResult? = null
        var failed = false

        runner.save(
            saveAction = { SaveResult("path", "uri") },
            onSuccess = { delivered = it },
            onError = { failed = true },
        )
        assertTrue(runner.isSaving)
        advanceUntilIdle()

        assertEquals(SaveResult("path", "uri"), delivered)
        assertFalse(failed)
        assertFalse(runner.isSaving)
    }

    @Test
    fun `save failure reports error and resets isSaving`() = runTest {
        val runner = ImageEditorSaveRunner(NoopEngine(), this)
        var delivered: SaveResult? = null
        var failed = false

        runner.save(
            saveAction = { null },
            onSuccess = { delivered = it },
            onError = { failed = true },
        )
        advanceUntilIdle()

        assertTrue(failed)
        assertEquals(null, delivered)
        assertFalse(runner.isSaving)
    }

    @Test
    fun `repeated taps while saving are ignored`() = runTest {
        val runner = ImageEditorSaveRunner(NoopEngine(), this)
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        var delivered: SaveResult? = null

        runner.save(
            saveAction = {
                calls++
                gate.await()
                SaveResult("first", "uri")
            },
            onSuccess = { delivered = it },
            onError = {},
        )
        assertTrue(runner.isSaving)
        runCurrent()

        runner.save(
            saveAction = {
                calls++
                SaveResult("second", "uri")
            },
            onSuccess = { delivered = it },
            onError = {},
        )
        assertEquals(1, calls)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("first", delivered?.path)
        assertFalse(runner.isSaving)
    }

    @Test
    fun `exception is mapped to error instead of crashing`() = runTest {
        val runner = ImageEditorSaveRunner(NoopEngine(), this)
        var failed = false

        runner.save(
            saveAction = { throw IllegalStateException("disk full") },
            onSuccess = {},
            onError = { failed = true },
        )
        advanceUntilIdle()

        assertTrue(failed)
        assertFalse(runner.isSaving)
    }

    @Test
    fun `saveBitmap 在后台线程合成位图`() = runTest {
        val runner = ImageEditorSaveRunner(NoopEngine(), this)
        val callerThread = Thread.currentThread()
        var produceThread: Thread? = null

        val result = runner.saveBitmap {
            produceThread = Thread.currentThread()
            null
        }

        assertNull(result)
        assertNotSame("合成是全尺寸位图绘制，必须离开调用方（主）线程", callerThread, produceThread)
    }

    @Test
    fun `cancellation is rethrown without reporting an error`() = runTest {
        val runner = ImageEditorSaveRunner(NoopEngine(), this)
        var failed = false

        runner.save(
            saveAction = { throw CancellationException("cancelled") },
            onSuccess = {},
            onError = { failed = true },
        )
        advanceUntilIdle()

        assertFalse("取消不能降级成保存失败", failed)
        assertFalse(runner.isSaving)
    }
}

/** 保存动作全部由测试 lambda 提供，引擎只需满足构造签名。 */
private class NoopEngine : ImageEditorEngine {
    override val saveProgress: Flow<Float> = emptyFlow()
    override suspend fun loadBitmap(path: String?, uri: String?, targetWidth: Int): Bitmap? = null
    override suspend fun save(bitmap: Bitmap): SaveResult? = null
}

package com.example.fragmject.core.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.fragmject.core.domain.repository.AlbumRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 相册查询的平台契约（Robolectric）：
 * 空 MediaStore 也要返回「所有照片」分组，保证选择器有稳定入口，而不是空列表。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Robolectric 4.16 最高支持 API 36，项目 targetSdk 37 需显式下探
class AlbumRepositoryImplTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `empty media store still yields the all photos bucket`() = runTest {
        val groups = AlbumRepositoryImpl(context).queryAlbums()

        assertEquals(1, groups.size)
        val all = groups.single()
        assertEquals(AlbumRepository.ALL_PHOTOS_ID, all.id)
        assertEquals("所有照片", all.name)
        assertEquals(0, all.count)
        assertEquals("没有图片时封面为空串", "", all.coverUri)
    }

    @Test
    fun `empty media store yields empty pages for all photos and a bucket`() = runTest {
        val repository = AlbumRepositoryImpl(context)

        val all = repository.queryImages(AlbumRepository.ALL_PHOTOS_ID, offset = 0, limit = 10)
        val bucket = repository.queryImages("bucket-1", offset = 0, limit = 10)

        assertTrue(all.images.isEmpty())
        assertFalse(all.hasMore)
        assertTrue(bucket.images.isEmpty())
        assertFalse(bucket.hasMore)
    }
}

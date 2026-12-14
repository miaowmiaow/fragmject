package com.example.fragmject.core.data.repository

import android.content.Context
import com.example.fragmject.core.android.platform.media.MediaStoreUtils
import com.example.fragmject.core.domain.repository.AlbumGroup
import com.example.fragmject.core.domain.repository.AlbumImage
import com.example.fragmject.core.domain.repository.AlbumPage
import com.example.fragmject.core.domain.repository.AlbumRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 相册查询 data 实现：相册摘要来自 [MediaStoreUtils.queryImageBuckets]，
 * 图片按页来自 [MediaStoreUtils.queryImages]，不一次性构造整库 MediaItem。
 */
@Singleton
class AlbumRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
) : AlbumRepository {

    companion object {
        private const val DEFAULT_BUCKET_NAME = "所有照片"
        private const val UNKNOWN_BUCKET_NAME = "未命名相册"
    }

    override suspend fun queryAlbums(): List<AlbumGroup> = withContext(Dispatchers.IO) {
        val buckets = MediaStoreUtils.queryImageBuckets(context)
        val total = buckets.sumOf { it.count }

        // 「所有照片」固定第一位；空库也保留该入口，选择器始终有稳定的默认相册。
        buildList {
            add(
                AlbumGroup(
                    id = AlbumRepository.ALL_PHOTOS_ID,
                    name = DEFAULT_BUCKET_NAME,
                    coverUri = buckets.firstOrNull()?.coverUri.orEmpty(),
                    count = total,
                ),
            )
            buckets.forEach { bucket ->
                add(
                    AlbumGroup(
                        id = bucket.id,
                        name = bucket.name.ifBlank { UNKNOWN_BUCKET_NAME },
                        coverUri = bucket.coverUri,
                        count = bucket.count,
                    ),
                )
            }
        }
    }

    override suspend fun queryImages(
        albumId: String,
        offset: Int,
        limit: Int,
    ): AlbumPage = withContext(Dispatchers.IO) {
        val bucketId = albumId.takeUnless { it == AlbumRepository.ALL_PHOTOS_ID }
        val page = MediaStoreUtils.queryImages(context, bucketId, offset, limit)
        AlbumPage(
            images = page.rows.map { row ->
                AlbumImage(
                    name = row.displayName,
                    uri = row.uri,
                    width = row.width,
                    height = row.height,
                    mimeType = row.mimeType,
                )
            },
            hasMore = page.hasMore,
        )
    }
}

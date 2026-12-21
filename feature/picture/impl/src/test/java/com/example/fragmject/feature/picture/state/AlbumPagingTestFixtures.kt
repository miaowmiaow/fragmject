package com.example.fragmject.feature.picture.state

import com.example.fragmject.core.domain.repository.AlbumGroup
import com.example.fragmject.core.domain.repository.AlbumImage
import com.example.fragmject.core.domain.repository.AlbumPage
import com.example.fragmject.core.domain.repository.AlbumRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestDispatcher

internal fun newPagingState(
    repo: AlbumRepository,
    dispatcher: TestDispatcher,
): AlbumPagingState = AlbumPagingState(
    albumRepository = repo,
    scope = CoroutineScope(dispatcher + SupervisorJob()),
    mapDispatcher = dispatcher,
)

internal fun image(name: String): AlbumImage =
    AlbumImage(name, "content://media/external/images/media/$name", 1, 1, "image/jpeg")

internal fun String.toUri() = android.net.Uri.parse(this)

internal class FakePagedAlbumRepository(
    private val pageSize: Int,
    private val total: Int,
) : AlbumRepository {
    private val images = (1..total).map { index ->
        AlbumImage(
            name = "image-$index",
            uri = "content://media/external/images/media/$index",
            width = 1,
            height = 1,
            mimeType = "image/jpeg",
        )
    }

    override suspend fun queryAlbums(): List<AlbumGroup> = listOf(
        AlbumGroup(
            id = AlbumRepository.ALL_PHOTOS_ID,
            name = "所有照片",
            coverUri = images.firstOrNull()?.uri.orEmpty(),
            count = total,
        ),
    )

    override suspend fun queryImages(albumId: String, offset: Int, limit: Int): AlbumPage {
        val end = minOf(offset + pageSize, images.size)
        return AlbumPage(images = images.subList(offset, end), hasMore = end < images.size)
    }
}

internal class FakeMultiAlbumRepository(private val albumCount: Int) : AlbumRepository {
    override suspend fun queryAlbums(): List<AlbumGroup> = (0 until albumCount).map { index ->
        AlbumGroup(id = "album-$index", name = "album-$index", coverUri = "", count = 1)
    }

    override suspend fun queryImages(albumId: String, offset: Int, limit: Int): AlbumPage =
        AlbumPage(
            images = listOf(
                AlbumImage(
                    name = "$albumId.jpg",
                    uri = "content://media/external/images/media/$albumId",
                    width = 1,
                    height = 1,
                    mimeType = "image/jpeg",
                ),
            ),
            hasMore = false,
        )
}

internal class ScriptedAlbumRepository(
    var albums: suspend () -> List<AlbumGroup>,
    var page: (String, Int, Int) -> AlbumPage = { _, _, _ -> AlbumPage(emptyList(), false) },
) : AlbumRepository {
    var imageCalls = 0

    override suspend fun queryAlbums(): List<AlbumGroup> = albums()

    override suspend fun queryImages(albumId: String, offset: Int, limit: Int): AlbumPage {
        imageCalls++
        return page(albumId, offset, limit)
    }
}

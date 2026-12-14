package com.example.fragmject.core.domain.repository

/**
 * 相册图片（纯数据模型，uri 用 String 保持 domain 纯净）。
 */
data class AlbumImage(
    val name: String,
    val uri: String,
    val width: Int,
    val height: Int,
    val mimeType: String,
)

/**
 * 相册分组（纯数据模型，只含元数据，不含图片列表）。
 *
 * [id] 为 MediaStore 的 BUCKET_ID（「所有照片」使用 [AlbumRepository.ALL_PHOTOS_ID]）；
 * [coverUri] 为最新一张图的 uri；[count] 为该相册有效图片总数。
 */
data class AlbumGroup(
    val id: String,
    val name: String,
    val coverUri: String,
    val count: Int,
)

/** 一页相册图片；[hasMore] 为 true 时调用方应继续加载下一页。 */
data class AlbumPage(
    val images: List<AlbumImage>,
    val hasMore: Boolean,
)

/**
 * 相册查询领域端口。
 *
 * 分两步：先查相册摘要（轻量、不含图片），再按当前相册分页查图，
 * 避免图库过万时一次性构造全部 MediaItem。
 */
interface AlbumRepository {
    suspend fun queryAlbums(): List<AlbumGroup>

    /**
     * 查询 [albumId] 的一页图片，按时间降序。
     *
     * @param albumId [ALL_PHOTOS_ID] 表示所有照片，其余为 BUCKET_ID
     * @param offset 已加载条数
     * @param limit 本页最多返回条数
     */
    suspend fun queryImages(albumId: String, offset: Int, limit: Int): AlbumPage

    companion object {
        const val ALL_PHOTOS_ID = "all"
    }
}

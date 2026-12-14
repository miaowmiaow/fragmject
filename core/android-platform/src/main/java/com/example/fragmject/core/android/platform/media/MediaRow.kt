package com.example.fragmject.core.android.platform.media

/**
 * MediaStore 查询的行模型：对媒体库游标行字段的中立封装（平台层）。
 *
 * 由 [MediaStoreUtils.queryImages] 填充，data-repository 据此分组映射为领域模型，
 * 不直接触碰 MediaStore 常量或 ContentUris。
 *
 * [uri] 为 content Uri 字符串，供领域模型直接使用。
 */
data class MediaRow(
    val uri: String,
    val bucket: String,
    val displayName: String,
    val size: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val dateModified: Long,
)

/**
 * 相册摘要：只含分组与封面，不含图片列表。
 *
 * [id] 为 MediaStore 的 BUCKET_ID，用于分页时过滤该相册；[count] 为有效图片总数。
 */
data class MediaBucketRow(
    val id: String,
    val name: String,
    val coverUri: String,
    val count: Int,
)

/** 一页图片及其后是否还有更多。 */
data class MediaImagePage(
    val rows: List<MediaRow>,
    val hasMore: Boolean,
)

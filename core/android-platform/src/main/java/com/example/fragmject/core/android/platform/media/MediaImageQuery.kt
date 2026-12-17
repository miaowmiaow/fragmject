package com.example.fragmject.core.android.platform.media

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "MediaImageQuery"

/**
 * 图库分页查询实现（相册摘要 + 图片分页）。
 *
 * 由 [MediaStoreUtils.queryImageBuckets] / [MediaStoreUtils.queryImages] 对外转发；
 * 独立成文件是为了把 MediaStore 写入逻辑与查询逻辑分开，并守住单文件 500 行上限。
 */
internal object MediaImageQuery {

    /**
     * 相册摘要（只含分组、封面与数量，不含图片列表）。
     *
     * 需要遍历整库，但只读取 _ID / BUCKET_ID / 名称 / SIZE 等轻量列，
     * 不为每张图构造 [MediaRow]，因此内存与耗时都远小于「一次性加载全部图片」。
     * 图片本身由 [queryImages] 按页加载。
     */
    suspend fun queryImageBuckets(context: Context): List<MediaBucketRow> =
        withContext(Dispatchers.IO) {
            val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Images.ImageColumns._ID,
                MediaStore.Images.ImageColumns.BUCKET_ID,
                MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,
                MediaStore.Images.ImageColumns.DATE_MODIFIED,
                MediaStore.Images.ImageColumns.SIZE,
            )
            // SQL 侧过滤 pending 空记录，分页与计数都不会被它们占位
            val selection = "${MediaStore.Images.ImageColumns.SIZE} > 0"
            val sortOrder = "${MediaStore.Images.ImageColumns.DATE_MODIFIED} DESC"

            val buckets = LinkedHashMap<String, MediaBucketRow>()
            val cursor = context.contentResolver.query(uri, projection, selection, null, sortOrder)
                ?: return@withContext emptyList()
            cursor.use {
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.ImageColumns._ID)
                val bucketIdCol =
                    cursor.getColumnIndexOrThrow(MediaStore.Images.ImageColumns.BUCKET_ID)
                val bucketNameCol =
                    cursor.getColumnIndexOrThrow(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)

                while (cursor.moveToNext()) {
                    val bucketId = cursor.getString(bucketIdCol)?.takeIf { it.isNotBlank() }
                        ?: continue
                    val existing = buckets[bucketId]
                    buckets[bucketId] = existing?.copy(count = existing.count + 1)
                        ?: MediaBucketRow(
                            id = bucketId,
                            name = cursor.getString(bucketNameCol).orEmpty(),
                            coverUri = ContentUris.withAppendedId(
                                uri,
                                cursor.getLong(idCol),
                            ).toString(),
                            count = 1,
                        )
                }
            }
            buckets.values.toList()
        }

    /**
     * 按页查询系统相册图片，过滤 pending 空记录。
     *
     * [bucketId] 为 null 表示「所有照片」；[offset] / [limit] 映射到 MediaProvider 的
     * QUERY_ARG_OFFSET / QUERY_ARG_LIMIT，排序固定为 DATE_MODIFIED DESC（最新在前）。
     *
     * Android 11+ 使用 query args（Android 16 的 MediaProvider 会拒绝 sortOrder 里的
     * LIMIT，报 `Invalid token LIMIT`）；API 30 以下退回游标跳过 offset 的兜底路径。
     * 多取一行判断 [MediaImagePage.hasMore]，不额外 count 全表。
     */
    suspend fun queryImages(
        context: Context,
        bucketId: String?,
        offset: Int,
        limit: Int,
    ): MediaImagePage = withContext(Dispatchers.IO) {
        if (limit <= 0 || offset < 0) return@withContext MediaImagePage(emptyList(), false)
        val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.ImageColumns._ID,
            MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,
            MediaStore.Images.ImageColumns.DATE_MODIFIED,
            MediaStore.Images.ImageColumns.DISPLAY_NAME,
            MediaStore.Images.ImageColumns.HEIGHT,
            MediaStore.Images.ImageColumns.MIME_TYPE,
            MediaStore.Images.ImageColumns.SIZE,
            MediaStore.Images.ImageColumns.WIDTH,
        )
        val bucketSelection = if (bucketId != null) {
            "${MediaStore.Images.ImageColumns.BUCKET_ID} = ?"
        } else {
            null
        }
        val sizeSelection = "${MediaStore.Images.ImageColumns.SIZE} > 0"
        val selection = if (bucketSelection != null) {
            "$bucketSelection AND $sizeSelection"
        } else {
            sizeSelection
        }
        val selectionArgs = bucketId?.let { arrayOf(it) }

        val rows = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.contentResolver.query(
                uri,
                projection,
                pagedQueryArgs(selection, selectionArgs, limit, offset),
                null,
            )?.use { it.readMediaRows(uri) } ?: emptyList()
        } else {
            queryLegacyPage(
                context = context,
                uri = uri,
                projection = projection,
                selection = selection,
                selectionArgs = selectionArgs,
                offset = offset,
                limit = limit,
            )
        }
        val hasMore = rows.size > limit
        MediaImagePage(
            rows = if (hasMore) rows.take(limit) else rows,
            hasMore = hasMore,
        )
    }

    /**
     * API 30 以下的兜底分页。
     *
     * 优先使用旧版本 MediaProvider 接受的 sortOrder `LIMIT/OFFSET`；若 OEM 抛异常或
     * 忽略 LIMIT（返回行数超过请求窗口），再退回「整表查询 + 游标跳过 offset」。
     */
    private fun queryLegacyPage(
        context: Context,
        uri: Uri,
        projection: Array<String>,
        selection: String,
        selectionArgs: Array<String>?,
        offset: Int,
        limit: Int,
    ): List<MediaRow> {
        val limitedSortOrder =
            "${MediaStore.Images.ImageColumns.DATE_MODIFIED} DESC LIMIT ${limit + 1} OFFSET $offset"
        val limited = try {
            context.contentResolver.query(
                uri,
                projection,
                selection,
                selectionArgs,
                limitedSortOrder,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Legacy LIMIT/OFFSET unsupported; fallback to cursor skip", e)
            null
        }
        if (limited != null) {
            val rows = limited.use { cursor ->
                if (cursor.count <= limit + 1) cursor.readMediaRows(uri) else null
            }
            if (rows != null) return rows
        }
        return context.contentResolver.query(
            uri,
            projection,
            selection,
            selectionArgs,
            "${MediaStore.Images.ImageColumns.DATE_MODIFIED} DESC",
        )?.use { it.readMediaRows(uri, offset = offset, maxRows = limit + 1) } ?: emptyList()
    }

    private fun pagedQueryArgs(
        selection: String,
        selectionArgs: Array<String>?,
        limit: Int,
        offset: Int,
    ): Bundle = Bundle().apply {
        putString(
            ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
            "${MediaStore.Images.ImageColumns.DATE_MODIFIED} DESC",
        )
        putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
        selectionArgs?.let {
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, it)
        }
        putInt(ContentResolver.QUERY_ARG_LIMIT, limit + 1)
        putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
    }

    private fun Cursor.readMediaRows(
        uri: Uri,
        offset: Int = 0,
        maxRows: Int = Int.MAX_VALUE,
    ): List<MediaRow> {
        val idCol = getColumnIndexOrThrow(MediaStore.Images.ImageColumns._ID)
        val bucketCol = getColumnIndexOrThrow(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
        val dateModifiedCol = getColumnIndexOrThrow(MediaStore.Images.ImageColumns.DATE_MODIFIED)
        val displayNameCol = getColumnIndexOrThrow(MediaStore.Images.ImageColumns.DISPLAY_NAME)
        val heightCol = getColumnIndexOrThrow(MediaStore.Images.ImageColumns.HEIGHT)
        val mimeTypeCol = getColumnIndexOrThrow(MediaStore.Images.ImageColumns.MIME_TYPE)
        val sizeCol = getColumnIndexOrThrow(MediaStore.Images.ImageColumns.SIZE)
        val widthCol = getColumnIndexOrThrow(MediaStore.Images.ImageColumns.WIDTH)

        val rows = ArrayList<MediaRow>()
        var skipped = 0
        while (skipped < offset && moveToNext()) {
            skipped++
        }
        while (rows.size < maxRows && moveToNext()) {
            val size = getLong(sizeCol)
            // 双保险：SQL 已过滤，个别 ROM 若忽略 selection 也不能把空记录带进来
            if (size <= 0L) continue
            val id = getLong(idCol)
            rows.add(
                MediaRow(
                    uri = ContentUris.withAppendedId(uri, id).toString(),
                    bucket = getString(bucketCol).orEmpty(),
                    displayName = getString(displayNameCol).orEmpty(),
                    size = size,
                    width = getInt(widthCol),
                    height = getInt(heightCol),
                    mimeType = getString(mimeTypeCol).orEmpty(),
                    dateModified = getLong(dateModifiedCol),
                )
            )
        }
        return rows
    }
}

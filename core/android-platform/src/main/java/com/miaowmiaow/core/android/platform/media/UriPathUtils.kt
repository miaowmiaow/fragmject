package com.miaowmiaow.core.android.platform.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri

/**
 * URI → 文件路径 转换工具。
 *
 * 从 `BitmapUtils` 中拆出（该类已按职责拆分、不再存在），属于纯数据路径操作，不依赖 Bitmap/UI。
 * 供 data 层媒体存储（MediaStoreUtils）等模块直接引用此文件。
 *
 * 所有解析失败路径都返回空串，不抛异常（PLAT-3）。
 */
fun Context.getBitmapPathFromUri(uri: Uri): String = when {
    DocumentsContract.isDocumentUri(this, uri) -> documentPath(uri)
    "content".equals(uri.scheme, ignoreCase = true) -> contentResolverQueryPath(uri)
    "file".equals(uri.scheme, ignoreCase = true) -> uri.path.toString()
    else -> ""
}

private fun Context.documentPath(uri: Uri): String {
    val docId = DocumentsContract.getDocumentId(uri)
    return when (uri.authority) {
        "com.android.providers.media.documents" -> mediaDocumentPath(docId)
        "com.android.providers.downloads.documents" -> downloadsDocumentPath(docId)
        else -> ""
    }
}

private fun Context.mediaDocumentPath(docId: String): String {
    val id = docId.substringAfter(':', missingDelimiterValue = "")
    if (id.isEmpty() || id.toLongOrNull() == null) return ""
    // docId 经 selectionArgs 传入，避免拼进 selection 造成注入或语法错误
    return contentResolverQueryPath(
        uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        selection = "${MediaStore.Images.Media._ID}=?",
        selectionArgs = arrayOf(id),
    )
}

private fun Context.downloadsDocumentPath(docId: String): String = when {
    docId.startsWith("raw:") -> docId.removePrefix("raw:")
    docId.startsWith("msf:") -> ""
    else -> docId.toLongOrNull()?.let { id ->
        val contentUri = ContentUris.withAppendedId(
            "content://downloads/public_downloads".toUri(),
            id,
        )
        contentResolverQueryPath(contentUri)
    }.orEmpty()
}

fun Context.contentResolverQueryPath(
    uri: Uri,
    selection: String = "",
    selectionArgs: Array<String>? = null,
): String {
    // 必须用 use：成功路径也曾直接 return，导致每次保存图片/视频都泄漏一个 Cursor
    val cursor = try {
        contentResolver.query(uri, null, selection, selectionArgs, null)
    } catch (_: Exception) {
        null
    } ?: return ""
    return cursor.use {
        if (it.moveToFirst()) {
            val index = it.getColumnIndex(MediaStore.Images.Media.DATA)
            if (index >= 0) it.getString(index) else ""
        } else {
            ""
        }
    }
}

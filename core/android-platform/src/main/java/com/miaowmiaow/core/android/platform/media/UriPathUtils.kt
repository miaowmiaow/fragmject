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
fun Context.getBitmapPathFromUri(uri: Uri): String {
    var imagePath = ""
    if (DocumentsContract.isDocumentUri(this, uri)) {
        val docId = DocumentsContract.getDocumentId(uri)
        when (uri.authority) {
            "com.android.providers.media.documents" -> {
                val id = docId.substringAfter(':', missingDelimiterValue = "")
                if (id.isNotEmpty() && id.toLongOrNull() != null) {
                    // docId 经 selectionArgs 传入，避免拼进 selection 造成注入或语法错误
                    imagePath = contentResolverQueryPath(
                        uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        selection = "${MediaStore.Images.Media._ID}=?",
                        selectionArgs = arrayOf(id),
                    )
                }
            }
            "com.android.providers.downloads.documents" -> {
                when {
                    docId.startsWith("raw:") -> imagePath = docId.removePrefix("raw:")
                    docId.startsWith("msf:") -> Unit
                    else -> {
                        val id = docId.toLongOrNull()
                        if (id != null) {
                            val contentUri = ContentUris.withAppendedId(
                                "content://downloads/public_downloads".toUri(),
                                id,
                            )
                            imagePath = contentResolverQueryPath(contentUri)
                        }
                    }
                }
            }
        }
    } else if ("content".equals(uri.scheme, ignoreCase = true)) {
        imagePath = contentResolverQueryPath(uri)
    } else if ("file".equals(uri.scheme, ignoreCase = true)) {
        imagePath = uri.path.toString()
    }
    return imagePath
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

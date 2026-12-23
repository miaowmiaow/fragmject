package com.miaowmiaow.core.ui.utils

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * API ≤28 把文件复制到公共相册（Pictures / Movies）需要 `WRITE_EXTERNAL_STORAGE`
 * （manifest 上 `maxSdkVersion=28`）；Android 10 起走 MediaStore，不再需要该权限。
 *
 * 放在 core:ui 供 WebView 图片保存与图片编辑 / 裁剪保存共用（feature 模块的允许依赖列表不含
 * core:android-platform）；只用到 android.content.Context，不引入 activity 依赖。
 */
@Suppress("DEPRECATION")
fun needsLegacyStoragePermission(context: Context): Boolean =
    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
        context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
        PackageManager.PERMISSION_GRANTED

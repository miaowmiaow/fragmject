package com.example.fragmject.feature.authenticator.scanner

import android.graphics.Color

/**
 * 扫码识别框与识别结果文字颜色（`android.graphics.Color` 口径）。
 *
 * 单独放在 `*Colors.kt`：规则 24 禁止 feature impl 散落硬编码颜色，
 * 颜色定义集中到该文件后规则放行，也便于与其它扫码 UI 统一调整。
 */
internal object QrScannerColors {
    val boundingStroke: Int = Color.YELLOW
    val contentBackground: Int = Color.YELLOW
    val contentText: Int = Color.DKGRAY
}

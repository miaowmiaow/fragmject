package com.example.fragmject.core.designsystem.icons

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 项目实际使用的 Material 扩展图标。
 *
 * 路径数据复制自 `androidx.compose.material:material-icons-extended:1.7.8`（Apache-2.0）。
 * 只为实际用到的 11 个图标保留定义，避免把扩展库的约 6400 个图标类带进编译类路径与 debug dex。
 */
object LocalIcons {

    val CameraAlt: ImageVector by lazy {
        materialIcon(name = "Filled.CameraAlt") {
                    materialPath {
                        moveTo(12.0f, 12.0f)
                        moveToRelative(-3.2f, 0.0f)
                        arcToRelative(3.2f, 3.2f, 0.0f,
                            isMoreThanHalf = true,
                            isPositiveArc = true,
                            dx1 = 6.4f,
                            dy1 = 0.0f
                        )
                        arcToRelative(3.2f, 3.2f, 0.0f,
                            isMoreThanHalf = true,
                            isPositiveArc = true,
                            dx1 = -6.4f,
                            dy1 = 0.0f
                        )
                    }
                    materialPath {
                        moveTo(9.0f, 2.0f)
                        lineTo(7.17f, 4.0f)
                        lineTo(4.0f, 4.0f)
                        curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                        verticalLineToRelative(12.0f)
                        curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                        horizontalLineToRelative(16.0f)
                        curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                        lineTo(22.0f, 6.0f)
                        curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                        horizontalLineToRelative(-3.17f)
                        lineTo(15.0f, 2.0f)
                        lineTo(9.0f, 2.0f)
                        close()
                        moveTo(12.0f, 17.0f)
                        curveToRelative(-2.76f, 0.0f, -5.0f, -2.24f, -5.0f, -5.0f)
                        reflectiveCurveToRelative(2.24f, -5.0f, 5.0f, -5.0f)
                        reflectiveCurveToRelative(5.0f, 2.24f, 5.0f, 5.0f)
                        reflectiveCurveToRelative(-2.24f, 5.0f, -5.0f, 5.0f)
                        close()
                    }
                }
    }

    val Crop: ImageVector by lazy {
        materialIcon(name = "Filled.Crop") {
                    materialPath {
                        moveTo(17.0f, 15.0f)
                        horizontalLineToRelative(2.0f)
                        verticalLineTo(7.0f)
                        curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                        horizontalLineTo(9.0f)
                        verticalLineToRelative(2.0f)
                        horizontalLineToRelative(8.0f)
                        verticalLineToRelative(8.0f)
                        close()
                        moveTo(7.0f, 17.0f)
                        verticalLineTo(1.0f)
                        horizontalLineTo(5.0f)
                        verticalLineToRelative(4.0f)
                        horizontalLineTo(1.0f)
                        verticalLineToRelative(2.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(10.0f)
                        curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                        horizontalLineToRelative(10.0f)
                        verticalLineToRelative(4.0f)
                        horizontalLineToRelative(2.0f)
                        verticalLineToRelative(-4.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(-2.0f)
                        horizontalLineTo(7.0f)
                        close()
                    }
                }
    }

    val EmojiEmotions: ImageVector by lazy {
        materialIcon(name = "Filled.EmojiEmotions") {
                    materialPath {
                        moveTo(11.99f, 2.0f)
                        curveTo(6.47f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
                        curveToRelative(0.0f, 5.52f, 4.47f, 10.0f, 9.99f, 10.0f)
                        curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
                        curveTo(22.0f, 6.48f, 17.52f, 2.0f, 11.99f, 2.0f)
                        close()
                        moveTo(8.5f, 8.0f)
                        curveTo(9.33f, 8.0f, 10.0f, 8.67f, 10.0f, 9.5f)
                        reflectiveCurveTo(9.33f, 11.0f, 8.5f, 11.0f)
                        reflectiveCurveTo(7.0f, 10.33f, 7.0f, 9.5f)
                        reflectiveCurveTo(7.67f, 8.0f, 8.5f, 8.0f)
                        close()
                        moveTo(12.0f, 18.0f)
                        curveToRelative(-2.28f, 0.0f, -4.22f, -1.66f, -5.0f, -4.0f)
                        horizontalLineToRelative(10.0f)
                        curveTo(16.22f, 16.34f, 14.28f, 18.0f, 12.0f, 18.0f)
                        close()
                        moveTo(15.5f, 11.0f)
                        curveToRelative(-0.83f, 0.0f, -1.5f, -0.67f, -1.5f, -1.5f)
                        reflectiveCurveTo(14.67f, 8.0f, 15.5f, 8.0f)
                        reflectiveCurveTo(17.0f, 8.67f, 17.0f, 9.5f)
                        reflectiveCurveTo(16.33f, 11.0f, 15.5f, 11.0f)
                        close()
                    }
                }
    }

    val GridOn: ImageVector by lazy {
        materialIcon(name = "Filled.GridOn") {
                    materialPath {
                        moveTo(20.0f, 2.0f)
                        lineTo(4.0f, 2.0f)
                        curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                        verticalLineToRelative(16.0f)
                        curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                        horizontalLineToRelative(16.0f)
                        curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                        lineTo(22.0f, 4.0f)
                        curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                        close()
                        moveTo(8.0f, 20.0f)
                        lineTo(4.0f, 20.0f)
                        verticalLineToRelative(-4.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(4.0f)
                        close()
                        moveTo(8.0f, 14.0f)
                        lineTo(4.0f, 14.0f)
                        verticalLineToRelative(-4.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(4.0f)
                        close()
                        moveTo(8.0f, 8.0f)
                        lineTo(4.0f, 8.0f)
                        lineTo(4.0f, 4.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(4.0f)
                        close()
                        moveTo(14.0f, 20.0f)
                        horizontalLineToRelative(-4.0f)
                        verticalLineToRelative(-4.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(4.0f)
                        close()
                        moveTo(14.0f, 14.0f)
                        horizontalLineToRelative(-4.0f)
                        verticalLineToRelative(-4.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(4.0f)
                        close()
                        moveTo(14.0f, 8.0f)
                        horizontalLineToRelative(-4.0f)
                        lineTo(10.0f, 4.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(4.0f)
                        close()
                        moveTo(20.0f, 20.0f)
                        horizontalLineToRelative(-4.0f)
                        verticalLineToRelative(-4.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(4.0f)
                        close()
                        moveTo(20.0f, 14.0f)
                        horizontalLineToRelative(-4.0f)
                        verticalLineToRelative(-4.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(4.0f)
                        close()
                        moveTo(20.0f, 8.0f)
                        horizontalLineToRelative(-4.0f)
                        lineTo(16.0f, 4.0f)
                        horizontalLineToRelative(4.0f)
                        verticalLineToRelative(4.0f)
                        close()
                    }
                }
    }

    val TextFields: ImageVector by lazy {
        materialIcon(name = "Filled.TextFields") {
                    materialPath {
                        moveTo(2.5f, 4.0f)
                        verticalLineToRelative(3.0f)
                        horizontalLineToRelative(5.0f)
                        verticalLineToRelative(12.0f)
                        horizontalLineToRelative(3.0f)
                        verticalLineTo(7.0f)
                        horizontalLineToRelative(5.0f)
                        verticalLineTo(4.0f)
                        horizontalLineTo(2.5f)
                        close()
                        moveTo(21.5f, 9.0f)
                        horizontalLineToRelative(-9.0f)
                        verticalLineToRelative(3.0f)
                        horizontalLineToRelative(3.0f)
                        verticalLineToRelative(7.0f)
                        horizontalLineToRelative(3.0f)
                        verticalLineToRelative(-7.0f)
                        horizontalLineToRelative(3.0f)
                        verticalLineTo(9.0f)
                        close()
                    }
                }
    }

    val PhotoLibrary: ImageVector by lazy {
        materialIcon(name = "Filled.PhotoLibrary") {
                    materialPath {
                        moveTo(22.0f, 16.0f)
                        lineTo(22.0f, 4.0f)
                        curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                        lineTo(8.0f, 2.0f)
                        curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                        verticalLineToRelative(12.0f)
                        curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                        horizontalLineToRelative(12.0f)
                        curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                        close()
                        moveTo(11.0f, 12.0f)
                        lineToRelative(2.03f, 2.71f)
                        lineTo(16.0f, 11.0f)
                        lineToRelative(4.0f, 5.0f)
                        lineTo(8.0f, 16.0f)
                        lineToRelative(3.0f, -4.0f)
                        close()
                        moveTo(2.0f, 6.0f)
                        verticalLineToRelative(14.0f)
                        curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                        horizontalLineToRelative(14.0f)
                        verticalLineToRelative(-2.0f)
                        lineTo(4.0f, 20.0f)
                        lineTo(4.0f, 6.0f)
                        lineTo(2.0f, 6.0f)
                        close()
                    }
                }
    }

    val ContentCopy: ImageVector by lazy {
        materialIcon(name = "Filled.ContentCopy") {
                    materialPath {
                        moveTo(16.0f, 1.0f)
                        lineTo(4.0f, 1.0f)
                        curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                        verticalLineToRelative(14.0f)
                        horizontalLineToRelative(2.0f)
                        lineTo(4.0f, 3.0f)
                        horizontalLineToRelative(12.0f)
                        lineTo(16.0f, 1.0f)
                        close()
                        moveTo(19.0f, 5.0f)
                        lineTo(8.0f, 5.0f)
                        curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                        verticalLineToRelative(14.0f)
                        curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                        horizontalLineToRelative(11.0f)
                        curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                        lineTo(21.0f, 7.0f)
                        curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                        close()
                        moveTo(19.0f, 21.0f)
                        lineTo(8.0f, 21.0f)
                        lineTo(8.0f, 7.0f)
                        horizontalLineToRelative(11.0f)
                        verticalLineToRelative(14.0f)
                        close()
                    }
                }
    }

    val Error: ImageVector by lazy {
        materialIcon(name = "Filled.Error") {
                    materialPath {
                        moveTo(12.0f, 2.0f)
                        curveTo(6.48f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
                        reflectiveCurveToRelative(4.48f, 10.0f, 10.0f, 10.0f)
                        reflectiveCurveToRelative(10.0f, -4.48f, 10.0f, -10.0f)
                        reflectiveCurveTo(17.52f, 2.0f, 12.0f, 2.0f)
                        close()
                        moveTo(13.0f, 17.0f)
                        horizontalLineToRelative(-2.0f)
                        verticalLineToRelative(-2.0f)
                        horizontalLineToRelative(2.0f)
                        verticalLineToRelative(2.0f)
                        close()
                        moveTo(13.0f, 13.0f)
                        horizontalLineToRelative(-2.0f)
                        lineTo(11.0f, 7.0f)
                        horizontalLineToRelative(2.0f)
                        verticalLineToRelative(6.0f)
                        close()
                    }
                }
    }

    val Fingerprint: ImageVector by lazy {
        materialIcon(name = "Filled.Fingerprint") {
                    materialPath {
                        moveTo(17.81f, 4.47f)
                        curveToRelative(-0.08f, 0.0f, -0.16f, -0.02f, -0.23f, -0.06f)
                        curveTo(15.66f, 3.42f, 14.0f, 3.0f, 12.01f, 3.0f)
                        curveToRelative(-1.98f, 0.0f, -3.86f, 0.47f, -5.57f, 1.41f)
                        curveToRelative(-0.24f, 0.13f, -0.54f, 0.04f, -0.68f, -0.2f)
                        curveToRelative(-0.13f, -0.24f, -0.04f, -0.55f, 0.2f, -0.68f)
                        curveTo(7.82f, 2.52f, 9.86f, 2.0f, 12.01f, 2.0f)
                        curveToRelative(2.13f, 0.0f, 3.99f, 0.47f, 6.03f, 1.52f)
                        curveToRelative(0.25f, 0.13f, 0.34f, 0.43f, 0.21f, 0.67f)
                        curveToRelative(-0.09f, 0.18f, -0.26f, 0.28f, -0.44f, 0.28f)
                        close()
                        moveTo(3.5f, 9.72f)
                        curveToRelative(-0.1f, 0.0f, -0.2f, -0.03f, -0.29f, -0.09f)
                        curveToRelative(-0.23f, -0.16f, -0.28f, -0.47f, -0.12f, -0.7f)
                        curveToRelative(0.99f, -1.4f, 2.25f, -2.5f, 3.75f, -3.27f)
                        curveTo(9.98f, 4.04f, 14.0f, 4.03f, 17.15f, 5.65f)
                        curveToRelative(1.5f, 0.77f, 2.76f, 1.86f, 3.75f, 3.25f)
                        curveToRelative(0.16f, 0.22f, 0.11f, 0.54f, -0.12f, 0.7f)
                        curveToRelative(-0.23f, 0.16f, -0.54f, 0.11f, -0.7f, -0.12f)
                        curveToRelative(-0.9f, -1.26f, -2.04f, -2.25f, -3.39f, -2.94f)
                        curveToRelative(-2.87f, -1.47f, -6.54f, -1.47f, -9.4f, 0.01f)
                        curveToRelative(-1.36f, 0.7f, -2.5f, 1.7f, -3.4f, 2.96f)
                        curveToRelative(-0.08f, 0.14f, -0.23f, 0.21f, -0.39f, 0.21f)
                        close()
                        moveTo(9.75f, 21.79f)
                        curveToRelative(-0.13f, 0.0f, -0.26f, -0.05f, -0.35f, -0.15f)
                        curveToRelative(-0.87f, -0.87f, -1.34f, -1.43f, -2.01f, -2.64f)
                        curveToRelative(-0.69f, -1.23f, -1.05f, -2.73f, -1.05f, -4.34f)
                        curveToRelative(0.0f, -2.97f, 2.54f, -5.39f, 5.66f, -5.39f)
                        reflectiveCurveToRelative(5.66f, 2.42f, 5.66f, 5.39f)
                        curveToRelative(0.0f, 0.28f, -0.22f, 0.5f, -0.5f, 0.5f)
                        reflectiveCurveToRelative(-0.5f, -0.22f, -0.5f, -0.5f)
                        curveToRelative(0.0f, -2.42f, -2.09f, -4.39f, -4.66f, -4.39f)
                        curveToRelative(-2.57f, 0.0f, -4.66f, 1.97f, -4.66f, 4.39f)
                        curveToRelative(0.0f, 1.44f, 0.32f, 2.77f, 0.93f, 3.85f)
                        curveToRelative(0.64f, 1.15f, 1.08f, 1.64f, 1.85f, 2.42f)
                        curveToRelative(0.19f, 0.2f, 0.19f, 0.51f, 0.0f, 0.71f)
                        curveToRelative(-0.11f, 0.1f, -0.24f, 0.15f, -0.37f, 0.15f)
                        close()
                        moveTo(16.92f, 19.94f)
                        curveToRelative(-1.19f, 0.0f, -2.24f, -0.3f, -3.1f, -0.89f)
                        curveToRelative(-1.49f, -1.01f, -2.38f, -2.65f, -2.38f, -4.39f)
                        curveToRelative(0.0f, -0.28f, 0.22f, -0.5f, 0.5f, -0.5f)
                        reflectiveCurveToRelative(0.5f, 0.22f, 0.5f, 0.5f)
                        curveToRelative(0.0f, 1.41f, 0.72f, 2.74f, 1.94f, 3.56f)
                        curveToRelative(0.71f, 0.48f, 1.54f, 0.71f, 2.54f, 0.71f)
                        curveToRelative(0.24f, 0.0f, 0.64f, -0.03f, 1.04f, -0.1f)
                        curveToRelative(0.27f, -0.05f, 0.53f, 0.13f, 0.58f, 0.41f)
                        curveToRelative(0.05f, 0.27f, -0.13f, 0.53f, -0.41f, 0.58f)
                        curveToRelative(-0.57f, 0.11f, -1.07f, 0.12f, -1.21f, 0.12f)
                        close()
                        moveTo(14.91f, 22.0f)
                        curveToRelative(-0.04f, 0.0f, -0.09f, -0.01f, -0.13f, -0.02f)
                        curveToRelative(-1.59f, -0.44f, -2.63f, -1.03f, -3.72f, -2.1f)
                        curveToRelative(-1.4f, -1.39f, -2.17f, -3.24f, -2.17f, -5.22f)
                        curveToRelative(0.0f, -1.62f, 1.38f, -2.94f, 3.08f, -2.94f)
                        curveToRelative(1.7f, 0.0f, 3.08f, 1.32f, 3.08f, 2.94f)
                        curveToRelative(0.0f, 1.07f, 0.93f, 1.94f, 2.08f, 1.94f)
                        reflectiveCurveToRelative(2.08f, -0.87f, 2.08f, -1.94f)
                        curveToRelative(0.0f, -3.77f, -3.25f, -6.83f, -7.25f, -6.83f)
                        curveToRelative(-2.84f, 0.0f, -5.44f, 1.58f, -6.61f, 4.03f)
                        curveToRelative(-0.39f, 0.81f, -0.59f, 1.76f, -0.59f, 2.8f)
                        curveToRelative(0.0f, 0.78f, 0.07f, 2.01f, 0.67f, 3.61f)
                        curveToRelative(0.1f, 0.26f, -0.03f, 0.55f, -0.29f, 0.64f)
                        curveToRelative(-0.26f, 0.1f, -0.55f, -0.04f, -0.64f, -0.29f)
                        curveToRelative(-0.49f, -1.31f, -0.73f, -2.61f, -0.73f, -3.96f)
                        curveToRelative(0.0f, -1.2f, 0.23f, -2.29f, 0.68f, -3.24f)
                        curveToRelative(1.33f, -2.79f, 4.28f, -4.6f, 7.51f, -4.6f)
                        curveToRelative(4.55f, 0.0f, 8.25f, 3.51f, 8.25f, 7.83f)
                        curveToRelative(0.0f, 1.62f, -1.38f, 2.94f, -3.08f, 2.94f)
                        reflectiveCurveToRelative(-3.08f, -1.32f, -3.08f, -2.94f)
                        curveToRelative(0.0f, -1.07f, -0.93f, -1.94f, -2.08f, -1.94f)
                        reflectiveCurveToRelative(-2.08f, 0.87f, -2.08f, 1.94f)
                        curveToRelative(0.0f, 1.71f, 0.66f, 3.31f, 1.87f, 4.51f)
                        curveToRelative(0.95f, 0.94f, 1.86f, 1.46f, 3.27f, 1.85f)
                        curveToRelative(0.27f, 0.07f, 0.42f, 0.35f, 0.35f, 0.61f)
                        curveToRelative(-0.05f, 0.23f, -0.26f, 0.38f, -0.47f, 0.38f)
                        close()
                    }
                }
    }

    val RotateRight: ImageVector by lazy {
        materialIcon(name = "AutoMirrored.Filled.RotateRight", autoMirror = true) {
                    materialPath {
                        moveTo(15.55f, 5.55f)
                        lineTo(11.0f, 1.0f)
                        verticalLineToRelative(3.07f)
                        curveTo(7.06f, 4.56f, 4.0f, 7.92f, 4.0f, 12.0f)
                        reflectiveCurveToRelative(3.05f, 7.44f, 7.0f, 7.93f)
                        verticalLineToRelative(-2.02f)
                        curveToRelative(-2.84f, -0.48f, -5.0f, -2.94f, -5.0f, -5.91f)
                        reflectiveCurveToRelative(2.16f, -5.43f, 5.0f, -5.91f)
                        lineTo(11.0f, 10.0f)
                        lineToRelative(4.55f, -4.45f)
                        close()
                        moveTo(19.93f, 11.0f)
                        curveToRelative(-0.17f, -1.39f, -0.72f, -2.73f, -1.62f, -3.89f)
                        lineToRelative(-1.42f, 1.42f)
                        curveToRelative(0.54f, 0.75f, 0.88f, 1.6f, 1.02f, 2.47f)
                        horizontalLineToRelative(2.02f)
                        close()
                        moveTo(13.0f, 17.9f)
                        verticalLineToRelative(2.02f)
                        curveToRelative(1.39f, -0.17f, 2.74f, -0.71f, 3.9f, -1.61f)
                        lineToRelative(-1.44f, -1.44f)
                        curveToRelative(-0.75f, 0.54f, -1.59f, 0.89f, -2.46f, 1.03f)
                        close()
                        moveTo(16.89f, 15.48f)
                        lineToRelative(1.42f, 1.41f)
                        curveToRelative(0.9f, -1.16f, 1.45f, -2.5f, 1.62f, -3.89f)
                        horizontalLineToRelative(-2.02f)
                        curveToRelative(-0.14f, 0.87f, -0.48f, 1.72f, -1.02f, 2.48f)
                        close()
                    }
                }
    }

    val Undo: ImageVector by lazy {
        materialIcon(name = "AutoMirrored.Filled.Undo", autoMirror = true) {
                    materialPath {
                        moveTo(12.5f, 8.0f)
                        curveToRelative(-2.65f, 0.0f, -5.05f, 0.99f, -6.9f, 2.6f)
                        lineTo(2.0f, 7.0f)
                        verticalLineToRelative(9.0f)
                        horizontalLineToRelative(9.0f)
                        lineToRelative(-3.62f, -3.62f)
                        curveToRelative(1.39f, -1.16f, 3.16f, -1.88f, 5.12f, -1.88f)
                        curveToRelative(3.54f, 0.0f, 6.55f, 2.31f, 7.6f, 5.5f)
                        lineToRelative(2.37f, -0.78f)
                        curveTo(21.08f, 11.03f, 17.15f, 8.0f, 12.5f, 8.0f)
                        close()
                    }
                }
    }
}

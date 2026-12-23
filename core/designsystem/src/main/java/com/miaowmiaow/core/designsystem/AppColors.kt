package com.miaowmiaow.core.designsystem

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * 全局主题颜色常量与 Material3 配色方案。
 *
 * 原置于 :app 的 [AppTheme] 中，现将颜色定义提升至 core:ui，
 * 使 feature 模块的共享 UI 组件可以直接引用，无需依赖 :app。
 *
 * 暗色模式切换逻辑仍保留在 :app 的 AppTheme Composable 中。
 */
object AppColors {
    val theme = Color(0xFF272A36)
    val blue = Color(0xFF508CEE)
    val green = Color(0xFF33CC99)
    val orange = Color(0xFFFF8B80)
    val pink = Color(0xFFFF6C6C)
    val red = Color(0xFFFF0000)
    val yellow = Color(0xFFFFB636)
    val alphaOrange = Color(0xB0FF8B80)

    /** 强调色按钮（如日历「新建日程」）上的白色前景，不随明暗主题变化。 */
    val onAccent = Color(0xFFFFFFFF)
    val alphaGray = Color(0x39F5F5F5)

    // 骨架屏（react-loading-skeleton 官方默认配色，原为 core:ui 内部常量）
    val skeletonBaseDark = Color(0xFF202020)
    val skeletonBaseLight = Color(0xFFEBEBEB)
    val skeletonHighlightDark = Color(0xFF444444)
    val skeletonHighlightLight = Color(0xFFF5F5F5)

    // 下拉刷新/上拉加载的容器底色与提示文字色（原为 core:ui 内硬编码值）
    val refreshContainer = Color(0xFF010101)
    val refreshHintText = Color(0xFF999999)

    // 图片选择/预览：下拉菜单容器底色与图片占位底色（原为 feature/picture/impl 内硬编码值）
    val menuContainer = Color(0xFF2B2B2B)
    val mediaPlaceholder = Color(0xFF333333)

    /** 漂浮宠物鱼的主色（原「灵动的红鲤鱼」朱红），见 `app/pet`。 */
    val fishBody = Color(0xFFF45C47)

    // 图片编辑器/预览/选择器的沉浸式深色 UI：固定黑底白字，不随明暗主题（图片编辑器惯例）。
    // 遮罩 / 占位文字 / 选中描边等透明度变体，统一用这两个令牌就地 copy(alpha)。
    val editorBackground = Color(0xFF000000)
    val editorOnBackground = Color(0xFFFFFFFF)

    /** 视频/图片覆盖层上的白色控件（如网页加载进度条），不随主题变化。 */
    val mediaOverlayContent = Color(0xFFFFFFFF)

    /** 半透明黑遮罩（30% 黑）：加载中/保存中盖住底层内容。 */
    val scrim = Color(0x4D000000)
}

val AppDarkColorScheme = darkColorScheme(
    // 显式给 primary：不写会落到 Material3 默认的紫色，Slider / Switch / 进度条等
    // 直接读 colorScheme.primary 的组件会与项目主题色（橙 #FF8B80，与底部导航选中色一致）割裂
    primary = Color(0xFFFF8B80),
    onPrimary = Color(0xFFCCCCCC),
    primaryContainer = Color(0xFF272A36),
    onPrimaryContainer = Color(0xFF999999),
    secondary = Color(0xFFFF8B80),
    onSecondary = Color(0xFF999999),
    secondaryContainer = Color(0xFF444444),
    onSecondaryContainer = Color(0xFFFF8B80),
    onTertiary = Color(0xFF666666),
    tertiaryContainer = Color(0xFF444444),
    onTertiaryContainer = Color(0xFF508CEE),
    background = Color(0xFF222222),
    // on* 是前景色，必须与对应底色有对比度：原先 #333 on #222 只有约 1.3:1
    onBackground = Color(0xFFE0E0E0),
    surface = Color(0xFF444444),
    onSurface = Color(0xFFFF8B80),
    surfaceVariant = Color(0xFF444444),
    onSurfaceVariant = Color(0xFFCCCCCC),
    outline = Color(0xFF888888),
    outlineVariant = Color(0xFF888888),
    error = Color(0xFFFF0000),
    onError = Color(0xFFFFFFFF),
    // 容器用稍暗的红：白字对比度从 4.0:1 提到约 5.9:1（12sp 警告文案也能达标）
    errorContainer = Color(0xFFCC0000),
    onErrorContainer = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFF444444),
    surfaceContainerHigh = Color(0xFF3D3D3D),
    surfaceContainerLow = Color(0xFF444444),
)

val AppLightColorScheme = lightColorScheme(
    // 与深色同一强调色，见 AppDarkColorScheme 的说明
    primary = Color(0xFFFF8B80),
    onPrimary = Color(0xFF333333),
    primaryContainer = Color(0xFF272A36),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFFFF8B80),
    onSecondary = Color(0xFF666666),
    secondaryContainer = Color(0xFFFFFFFF),
    onSecondaryContainer = Color(0xFFFF8B80),
    onTertiary = Color(0xFF999999),
    tertiaryContainer = Color(0xFFFFFFFF),
    onTertiaryContainer = Color(0xFF508CEE),
    background = Color(0xFFF5F5F5),
    onBackground = Color(0xFF666666),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFFFF8B80),
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF272A36),
    outline = Color(0xFFF0F0F0),
    outlineVariant = Color(0xFFF0F0F0),
    error = Color(0xFFFF0000),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFCC0000),
    onErrorContainer = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFC5C5C5),
    surfaceContainerLow = Color(0xFFFFFFFF),
)

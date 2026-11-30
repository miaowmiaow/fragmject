package com.example.fragmject.feature.user.ui.user

/**
 * 用户中心折叠头部里「昵称」的横向布局（单位全是 px）。
 *
 * 为什么不能沿用「文字中心 + 固定偏移」：长昵称（如邮箱）会以中心点向左右对称撑开，
 * 折叠态下就盖住了左侧的头像与返回按钮。这里改为按**文字左边缘**锚定：
 * - 折叠（percent = 0）：左边缘 = 头像右边缘 + [gap]，最大宽度只到屏幕右侧留白为止，超出单行省略；
 * - 展开（percent = 1）：整体水平居中（在头像下方，与头像不在同一行，无需避让）。
 *
 * 中间态在两者之间线性插值，只在布局阶段读折叠进度，不触发重组。
 *
 * @param boxWidth 头部容器的真实宽度
 * @param avatarCenterX 折叠态头像中心的横坐标
 * @param avatarHalf 折叠态头像尺寸的一半
 * @param gap 头像与昵称的间距
 * @param endPadding 折叠态昵称右侧留白
 * @param sidePadding 展开态昵称左右留白
 */
internal class NicknameGeometry(
    private val boxWidth: Float,
    avatarCenterX: Float,
    avatarHalf: Float,
    gap: Float,
    endPadding: Float,
    sidePadding: Float,
) {
    /** 折叠态昵称左边缘（紧贴头像右侧）。 */
    val collapsedLeft: Float = avatarCenterX + avatarHalf + gap

    private val collapsedMaxWidth: Float = (boxWidth - collapsedLeft - endPadding).coerceAtLeast(0f)
    private val expandedMaxWidth: Float = (boxWidth - 2f * sidePadding).coerceAtLeast(0f)

    /** 昵称允许的最大宽度，随折叠进度在两个状态之间插值。 */
    fun maxWidth(percent: Float): Float = lerp(collapsedMaxWidth, expandedMaxWidth, percent)

    /** 昵称左边缘；[textWidth] 是已按 [maxWidth] 限制后实测出的文字宽度。 */
    fun left(percent: Float, textWidth: Float): Float =
        lerp(collapsedLeft, (boxWidth - textWidth) / 2f, percent)

    private fun lerp(start: Float, stop: Float, fraction: Float): Float =
        start + (stop - start) * fraction
}

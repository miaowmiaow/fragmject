package com.example.fragmject.feature.user.ui.mycoin

/**
 * 「我的积分」折叠头部里标题与积分数的横向布局（单位全是 px）。
 *
 * 旧实现把两段文字都按「文字中心 + 写死的偏移」摆放，偏移里内置了「标签约 64dp 宽」的假设：
 * 应用内字号放大后标签会向左压到返回箭头，积分数一长又会压到标签。这里改为按**左边缘**锚定，
 * 并且数字紧跟在标签**实测宽度**之后：
 * - 折叠（percent = 0）：标签从返回按钮右缘开始，积分数紧随其后（间距 [gap]），
 *   最大宽度不越过右侧排行榜按钮；
 * - 展开（percent = 1）：两者各自水平居中（上下分行，无需避让）。
 *
 * 中间态线性插值。
 *
 * @param boxWidth 头部容器的真实宽度
 * @param startInset 左侧返回按钮占用的宽度
 * @param endInset 右侧排行榜按钮占用的宽度
 * @param gap 折叠态标签与积分数之间的间距
 * @param sidePadding 展开态积分数左右留白
 */
internal class MyCoinTitleGeometry(
    private val boxWidth: Float,
    private val startInset: Float,
    private val endInset: Float,
    private val gap: Float,
    private val sidePadding: Float,
) {
    /** 标签左边缘：折叠贴着返回按钮，展开居中。 */
    fun labelLeft(percent: Float, labelWidth: Float): Float =
        lerp(startInset, (boxWidth - labelWidth) / 2f, percent)

    /** 积分数最大宽度：折叠不越过排行榜按钮，展开保留左右留白。 */
    fun numberMaxWidth(percent: Float, labelWidth: Float): Float {
        val collapsed = (boxWidth - collapsedNumberLeft(labelWidth) - endInset).coerceAtLeast(0f)
        val expanded = (boxWidth - 2f * sidePadding).coerceAtLeast(0f)
        return lerp(collapsed, expanded, percent)
    }

    /** 积分数左边缘：折叠紧跟标签，展开居中；[numberWidth] 是已按 [numberMaxWidth] 限制后实测的宽度。 */
    fun numberLeft(percent: Float, labelWidth: Float, numberWidth: Float): Float =
        lerp(collapsedNumberLeft(labelWidth), (boxWidth - numberWidth) / 2f, percent)

    private fun collapsedNumberLeft(labelWidth: Float): Float = startInset + labelWidth + gap

    private fun lerp(start: Float, stop: Float, fraction: Float): Float =
        start + (stop - start) * fraction
}

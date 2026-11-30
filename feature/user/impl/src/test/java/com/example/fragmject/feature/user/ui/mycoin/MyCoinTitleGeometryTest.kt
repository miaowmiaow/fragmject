package com.example.fragmject.feature.user.ui.mycoin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「我的积分」折叠头部：折叠态标签不压返回按钮、积分数紧跟标签且不压排行榜按钮，展开态各自居中。
 *
 * 数值取 3x 密度的 1080px 宽屏：返回按钮、排行榜按钮各占 48dp = 144px。
 */
class MyCoinTitleGeometryTest {

    private val boxWidth = 1080f
    private val buttonWidth = 144f
    private val gap = 30f
    private val sidePadding = 48f

    private val geometry = MyCoinTitleGeometry(
        boxWidth = boxWidth,
        startInset = buttonWidth,
        endInset = buttonWidth,
        gap = gap,
        sidePadding = sidePadding,
    )

    @Test
    fun collapsed_labelStartsAtBackButtonEdge_regardlessOfLabelWidth() {
        // 旧实现按标签中心摆放，字号放大后标签变宽会向左压到返回箭头
        assertEquals(buttonWidth, geometry.labelLeft(0f, labelWidth = 192f), 0.001f)
        assertEquals(buttonWidth, geometry.labelLeft(0f, labelWidth = 400f), 0.001f)
    }

    @Test
    fun collapsed_numberFollowsMeasuredLabelWidth() {
        val narrow = geometry.numberLeft(0f, labelWidth = 192f, numberWidth = 150f)
        val wide = geometry.numberLeft(0f, labelWidth = 280f, numberWidth = 150f)

        assertEquals(buttonWidth + 192f + gap, narrow, 0.001f)
        assertEquals("标签变宽，数字必须跟着右移而不是压住标签", narrow + (280f - 192f), wide, 0.001f)
    }

    @Test
    fun collapsed_longNumber_isCappedBeforeRankButton() {
        val labelWidth = 192f
        val max = geometry.numberMaxWidth(0f, labelWidth)
        val left = geometry.numberLeft(0f, labelWidth, numberWidth = max)

        assertEquals("折叠态右边缘应恰好停在排行榜按钮左侧", boxWidth - buttonWidth, left + max, 0.001f)
    }

    @Test
    fun expanded_labelAndNumberAreCentered() {
        assertEquals((boxWidth - 200f) / 2f, geometry.labelLeft(1f, labelWidth = 200f), 0.001f)
        assertEquals(
            (boxWidth - 500f) / 2f,
            geometry.numberLeft(1f, labelWidth = 200f, numberWidth = 500f),
            0.001f,
        )
    }

    @Test
    fun expanded_numberMaxWidthKeepsSidePadding() {
        assertEquals(boxWidth - 2f * sidePadding, geometry.numberMaxWidth(1f, labelWidth = 200f), 0.001f)
    }

    @Test
    fun collapsed_veryWideLabel_numberMaxWidthNeverNegative() {
        assertTrue(geometry.numberMaxWidth(0f, labelWidth = 5000f) >= 0f)
    }
}

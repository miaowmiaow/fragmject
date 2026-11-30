package com.example.fragmject.feature.user.ui.user

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 折叠头部昵称布局：折叠态必须落在头像右侧且不超出屏幕，展开态居中。
 *
 * 数值取 3x 密度的 1080px 宽屏：标题栏 45dp = 135px，折叠头像是 0.75 倍，
 * 头像中心在 1.5 倍标题栏处（与 UserScreen 里头像的偏移公式一致）。
 */
class NicknameGeometryTest {

    private val boxWidth = 1080f
    private val titleBar = 135f
    private val avatarHalf = titleBar * 0.75f / 2f
    private val avatarCenterX = titleBar * 1.5f
    private val backButtonRight = 144f

    private val geometry = NicknameGeometry(
        boxWidth = boxWidth,
        avatarCenterX = avatarCenterX,
        avatarHalf = avatarHalf,
        gap = 24f,
        endPadding = 36f,
        sidePadding = 48f,
    )

    @Test
    fun collapsed_nicknameStartsRightOfAvatar_andClearsBackButton() {
        val left = geometry.left(percent = 0f, textWidth = 300f)

        assertTrue("昵称不能压到头像：left=$left", left >= avatarCenterX + avatarHalf)
        assertTrue("昵称不能压到返回按钮：left=$left", left > backButtonRight)
    }

    @Test
    fun collapsed_longNickname_isCappedBeforeScreenEdge() {
        val max = geometry.maxWidth(percent = 0f)
        val left = geometry.left(percent = 0f, textWidth = max)

        assertEquals("折叠态右边缘应恰好停在右侧留白处", boxWidth - 36f, left + max, 0.001f)
    }

    @Test
    fun collapsed_leftEdgeDoesNotDependOnTextWidth() {
        // 旧实现以文字中心对齐，宽度一变左边缘就跟着变；新实现左边缘固定
        assertEquals(
            geometry.left(0f, textWidth = 100f),
            geometry.left(0f, textWidth = 700f),
            0.001f,
        )
    }

    @Test
    fun expanded_nicknameIsCentered() {
        val width = 400f
        assertEquals((boxWidth - width) / 2f, geometry.left(percent = 1f, textWidth = width), 0.001f)
    }

    @Test
    fun expanded_maxWidthKeepsSidePadding() {
        assertEquals(boxWidth - 2f * 48f, geometry.maxWidth(percent = 1f), 0.001f)
    }

    @Test
    fun collapsed_veryNarrowBox_maxWidthNeverNegative() {
        val narrow = NicknameGeometry(
            boxWidth = 200f,
            avatarCenterX = avatarCenterX,
            avatarHalf = avatarHalf,
            gap = 24f,
            endPadding = 36f,
            sidePadding = 48f,
        )

        assertTrue(narrow.maxWidth(percent = 0f) >= 0f)
    }
}

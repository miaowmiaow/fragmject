package com.example.fragmject.feature.picture.ui.selector

import androidx.compose.runtime.Stable

/**
 * 选择页顶栏交互：返回、确定、展开相册菜单与切换相册。
 *
 * 网格内的拍照/勾选/分页动作见 [SelectorGridActions]。
 */
@Stable
internal class SelectorActions(
    val onBack: () -> Unit,
    val onConfirm: () -> Unit,
    val onExpandMenu: (Boolean) -> Unit,
    val onSelectAlbum: (String) -> Unit,
)

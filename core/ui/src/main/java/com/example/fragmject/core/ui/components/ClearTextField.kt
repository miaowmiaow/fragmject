package com.example.fragmject.core.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextFieldDefaults.indicatorLine
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/**
 * 带清除按钮的单行输入框（state-based）。
 *
 * Compose 1.13 弃用了 value-based `BasicTextField` 与 `VisualTransformation`，
 * 因此文本状态由调用方持有的 [TextFieldState] 承载：读文本用 `state.text`，
 * 程序化写入用 `setTextAndPlaceCursorAtEnd` / `clearText`。
 *
 * [onKeyboardAction] 传 `null` 走框架默认动作（`ImeAction.Next` 会自动移动焦点）。
 */
@Composable
fun ClearTextField(
    state: TextFieldState,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle.Default,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    colors: TextFieldColors = TextFieldDefaults.colors()
) {
    val textColor = textStyle.color.takeOrElse {
        val focused by interactionSource.collectIsFocusedAsState()
        when {
            !enabled -> colors.disabledTextColor
            isError -> colors.errorTextColor
            focused -> colors.focusedTextColor
            else -> colors.unfocusedTextColor
        }
    }
    val mergedTextStyle = textStyle.merge(TextStyle(color = textColor))
    BasicTextField(
        state = state,
        enabled = enabled,
        readOnly = readOnly,
        modifier = modifier
            .clipToBounds()
            .indicatorLine(enabled, isError, interactionSource, colors),
        textStyle = mergedTextStyle,
        cursorBrush = SolidColor(mergedTextStyle.color),
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        lineLimits = TextFieldLineLimits.SingleLine,
        decorator = { innerTextField ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (leadingIcon != null) {
                    leadingIcon()
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (state.text.isBlank() && placeholder != null) {
                        placeholder()
                    }
                    innerTextField()
                }
                if (trailingIcon != null) {
                    trailingIcon()
                }
                if (state.text.isNotBlank()) {
                    IconButton(
                        modifier = Modifier.padding(vertical = 6.dp),
                        onClick = onClear
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Clear,
                            contentDescription = null,
                            tint = textStyle.color
                        )
                    }
                }
            }
        }
    )
}

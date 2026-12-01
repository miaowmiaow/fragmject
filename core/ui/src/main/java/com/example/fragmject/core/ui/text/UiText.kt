package com.example.fragmject.core.ui.text

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/**
 * ViewModel 面向 UI 的文本：资源引用或运行时字符串。
 *
 * ViewModel 不持有 Context；校验/事件消息用 [Res] 指向模块 strings.xml，
 * 由 UI（组合期用 [asString]，非组合期用 [resolve]）解析。
 */
sealed interface UiText {

    data class Raw(val value: String) : UiText

    data class Res(
        @StringRes val id: Int,
        val args: List<Any> = emptyList(),
    ) : UiText

    companion object {
        fun raw(value: String): UiText = Raw(value)

        fun res(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())
    }
}

/** 组合期解析（`stringResource` 会跟随语言/配置变化重组）。 */
// stringResource 的 vararg 必须 spread；消息量级很小，数组拷贝开销可忽略
@Suppress("SpreadOperator")
@Composable
fun UiText.asString(): String = when (this) {
    is UiText.Raw -> value
    is UiText.Res -> stringResource(id, *args.toTypedArray())
}

/** 非组合期解析（事件收集、Toast 等）。 */
@Suppress("SpreadOperator")
fun UiText.resolve(context: Context): String = when (this) {
    is UiText.Raw -> value
    is UiText.Res -> context.getString(id, *args.toTypedArray())
}

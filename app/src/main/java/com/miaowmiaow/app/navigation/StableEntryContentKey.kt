package com.miaowmiaow.app.navigation

import androidx.navigation3.runtime.NavKey
import com.miaowmiaow.core.navigation.contract.SingletonNavKey

/**
 * NavEntry 的 `contentKey`（SaveableStateHolder 的键，决定 entry 内的 `rememberSaveable`
 * 能否跨进程重建恢复）。
 *
 * 库默认值 `"$key:${key::class}"` 对 `data class` 是结构化字符串，跨进程稳定；
 * 但 **`object` NavKey 走的是 `Any.toString()` = `类名@identityHash`**，每次进程重建都变号，
 * 于是这类页面（如 `PictureSelectorNavKey`）里的 `rememberSaveable` 会整批静默丢失。
 * 因此 [SingletonNavKey] 单例 key 直接用类名作 contentKey（本身即唯一且跨进程稳定）；
 * 带参数的 key 保持「结构化 `toString()` + 类名」，参数变化即得到不同键。
 *
 * 不依赖 `KClass.objectInstance` / `KClass` 的反射实现，避免为此在 app 运行时引入
 * kotlin-reflect；类名取 `KClass.qualifiedName`（stdlib 直接读 Java Class 名，无需反射实现），
 * 匿名/局部类回退到 `javaClass.name`。
 */
internal fun stableEntryContentKey(key: NavKey): Any {
    val className = key::class.qualifiedName ?: key.javaClass.name
    return if (key is SingletonNavKey) className else "$key:$className"
}

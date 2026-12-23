package com.miaowmiaow.core.navigation.contract

import androidx.navigation3.runtime.NavKey

/**
 * 标记接口：**无参数的单例路由 key**（Kotlin `object`）需要实现的契约。
 *
 * 为什么需要它：Navigation 3 的 `NavEntry.contentKey` 决定 `rememberSaveable` 的保存键。
 * `data class` key 的 `toString()` 是结构化字符串、跨进程稳定；而 `object` key 默认走
 * `Any.toString()`（`类名@identityHash`），每次进程重建都变号，导致 entry 内的
 * `rememberSaveable` 整批丢失。
 *
 * 组合根 `stableEntryContentKey` 原先靠 `KClass.objectInstance` 识别单例，而那需要
 * `kotlin-reflect`；改为显式标记后不再依赖反射，新增 `object` NavKey 时显式实现本接口即可
 * （漏实现不会崩溃，但会退化为不稳定的默认键，见 `docs/navigation.md` §4.1）。
 */
interface SingletonNavKey : NavKey

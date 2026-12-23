package com.miaowmiaow.convention.policy

import org.gradle.api.Project

/**
 * 加固增强项（StringFog / 资源混淆 / DEX 壳）的统一旁路开关。
 *
 * 各增强项默认关闭（`:security` 的 StringFog 例外，默认开启），分别由
 * `-PenableStringFog` / `-PenableResObf` / `-PenableDexShell` 显式开启。
 *
 * 为什么额外提供 `-PdisableHardening=true`：
 * - 升级 AGP / Kotlin / ASM 等构建依赖时，先用全局旁路跑一条「什么都不插桩、不打壳」的
 *   基线构建，能把「构建链本身失败」与「加固增强项失败」分开定位；
 * - 优先级最高：即使命令行同时带了 `-PenableStringFog=true` 等开关，也一律强制关闭，
 *   避免排查时因为某个开关漏关而误判。
 */
internal object HardeningPolicy {

    /** 全局旁路开关：`-PdisableHardening=true`。 */
    const val PROP_DISABLE_ALL = "disableHardening"

    /** 全局旁路是否生效（用于默认开启、只提供 disable 开关的增强项，如 `:security` 的 StringFog）。 */
    fun isDisabled(project: Project): Boolean =
        resolveDisabled(project.providers.gradleProperty(PROP_DISABLE_ALL).orNull)

    /** 某个「显式开启」型加固增强项最终是否启用：全局旁路优先，其次看各自开关（缺省取 [default]）。 */
    fun enabled(project: Project, flag: String, default: Boolean): Boolean = resolveEnabled(
        disabledAll = project.providers.gradleProperty(PROP_DISABLE_ALL).orNull,
        flagValue = project.providers.gradleProperty(flag).orNull,
        default = default,
    )

    internal fun resolveDisabled(disabledAll: String?): Boolean =
        disabledAll?.trim()?.toBoolean() == true

    /** 纯逻辑解析，便于 JVM 单测覆盖优先级。 */
    internal fun resolveEnabled(disabledAll: String?, flagValue: String?, default: Boolean): Boolean {
        return !resolveDisabled(disabledAll) && flagValue?.trim()?.toBoolean() ?: default
    }
}

/**
 * 唯一的公开开关解析入口：各模块脚本（含 app 的 manifest 占位符与 build-logic 的加固配置）
 * 必须调用本函数，避免有一处绕过 `-PdisableHardening=true` 造成开关不一致。
 */
fun Project.isHardeningEnabled(flag: String, default: Boolean): Boolean =
    HardeningPolicy.enabled(this, flag, default)

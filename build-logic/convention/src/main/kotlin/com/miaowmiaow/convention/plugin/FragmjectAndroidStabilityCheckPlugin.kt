package com.miaowmiaow.convention.plugin

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import com.miaowmiaow.convention.policy.ComposeStabilityConfigValidator
import com.miaowmiaow.convention.policy.validate

/**
 * Compose 稳定性配置校验插件（id = "fragmject.android.stability-check"）。
 *
 * 在根项目注册 `verifyComposeStabilityConfig` 任务，做双向校验：
 * 1. 配置 → 源码：`compose_stability_config.conf` 中每个类必须在 `core/model/src/main` 有声明（无幽灵类）；
 * 2. 源码 → 配置：`core/model` 中满足稳定数据类条件、且未在排除清单中的类必须出现在配置中。
 *
 * 稳定性口径、文本解析边界与显式排除清单（`defaultExcludedTypes`）见
 * [ComposeStabilityConfigValidator]。本插件只负责读取文件并把校验失败转为 Gradle 错误。
 *
 * ## compose_stability_config.conf 维护规则
 * 该文件由 Compose 编译器直接解析，格式为「每行一个类名 pattern」，不支持 # 注释：
 * 1. 仅收录「主构造属性全为 val、字段类型稳定（基础类型/可空/只读集合或稳定 data class）」的数据类；
 * 2. 含 var 可变字段、继承可变基类或持有不稳定类型的类不要收录；
 * 3. 新增满足条件的 core/model 数据类必须追加到配置，否则 `verifyComposeStabilityConfig` 失败；
 * 4. 删除/重命名数据类后必须同步移出配置与排除清单，否则任务失败。
 */
class FragmjectAndroidStabilityCheckPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        if (target != target.rootProject) return
        val rootDir = target.rootProject.projectDir

        target.tasks.register("verifyComposeStabilityConfig") {
            group = "verification"
            description = "校验 compose_stability_config.conf 与 core/model 稳定数据类双向一致"

            doLast {
                val configFile = rootDir.resolve("compose_stability_config.conf")
                if (!configFile.exists()) {
                    throw GradleException("未找到稳定性配置文件：${configFile.name}")
                }
                val configuredTypes = configFile.readLines()

                val sourceDir = rootDir.resolve("core/model/src/main")
                val sourceFiles = if (sourceDir.exists()) {
                    sourceDir.walkTopDown()
                        .filter { it.isFile && it.extension == "kt" }
                        .associate { file ->
                            file.relativeTo(rootDir).invariantSeparatorsPath to file.readText()
                        }
                } else {
                    emptyMap()
                }

                val result = ComposeStabilityConfigValidator.validate(
                    sourceFiles = sourceFiles,
                    configuredTypes = configuredTypes,
                )
                if (!result.isValid) {
                    throw GradleException(result.errorMessage())
                }
            }
        }
    }
}
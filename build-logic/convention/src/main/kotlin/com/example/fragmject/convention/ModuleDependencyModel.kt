package com.example.fragmject.convention

import org.gradle.api.Project
import org.gradle.api.artifacts.ExternalModuleDependency
import org.gradle.api.artifacts.ProjectDependency

/**
 * 配置阶段采集出的、与 Gradle 模型无关的依赖图输入（纯字符串，可安全进入配置缓存）。
 *
 * 同一份模型同时喂给 `verifyModuleDependencies`（合法性判定）与
 * `graphDump` / `graphUpdate`（可读图），保证「校验用的边」与「画出来的边」不会分叉。
 * 两者共用采集逻辑，禁止为画图另做一套扫描。
 */
internal class GuardModel(
    /** 模块路径 -> 直接依赖的模块路径。 */
    val edges: Map<String, List<String>>,
    /** 模块路径 -> 本模块显式声明的 `androidx.core` 构件名；仅含参与隐式依赖校验的模块。 */
    val declaredCoreArtifacts: Map<String, List<String>>,
    /** 模块路径 -> 是否显式声明 `javax.inject`；仅含参与隐式依赖校验的模块。 */
    val declaredJavaxInject: Map<String, Boolean>,
    /** 模块目录（相对根目录，`/` 分隔） -> 模块路径。 */
    val sourceRoots: Map<String, String>,
)

/** 采集全部子项目的依赖图信息。只在配置阶段调用（`projectsEvaluated`）。 */
internal fun collectGuardModel(root: Project): GuardModel {
    val rootDir = root.projectDir
    val edges = mutableMapOf<String, List<String>>()
    val declared = mutableMapOf<String, List<String>>()
    val declaredJavax = mutableMapOf<String, Boolean>()
    val sourceRoots = mutableMapOf<String, String>()

    for (sub in root.subprojects) {
        // Gradle 会为 include(":feature:home:api") 自动创建中间项目 :feature / :feature:home：
        // 它们没有 build 文件、没有源码、也不可能有依赖，不应作为节点出现在依赖图里。
        if (!sub.buildFile.exists()) continue
        // 目录映射对所有模块都要有：任务按目录把源码文件归属到模块，
        // 缺映射会让文件无法归属而失败（见 VerifyModuleDependenciesTask）。
        sourceRoots[sub.projectDir.relativeTo(rootDir).invariantSeparatorsPath] = sub.path
        // 测试专用模块不进生产依赖图，也不参与隐式依赖校验
        if (sub.path in TEST_ONLY_MODULES) continue
        edges[sub.path] = declaredProjectDependencies(sub)
        declared[sub.path] = declaredCoreArtifacts(sub)
        declaredJavax[sub.path] = declaresJavaxInject(sub)
    }
    return GuardModel(edges, declared, declaredJavax, sourceRoots)
}

/** 是否在非测试配置里显式声明了 `javax.inject:javax.inject`。 */
private fun declaresJavaxInject(sub: Project): Boolean =
    sub.configurations.any { config ->
        !config.name.contains("test", ignoreCase = true) &&
            config.allDependencies.any { dependency ->
                dependency is ExternalModuleDependency &&
                    dependency.group == "javax.inject" &&
                    dependency.name == "javax.inject"
            }
    }

/** 模块的直接依赖边（排除测试配置）；模块路径已排序，保证任务输入稳定。 */
private fun declaredProjectDependencies(sub: Project): List<String> {
    val projectDeps = mutableSetOf<String>()
    for (config in sub.configurations) {
        val name = config.name
        if (name.contains("test", ignoreCase = true) ||
            name.contains("androidTest", ignoreCase = true)
        ) {
            continue
        }
        for (dependency in config.allDependencies) {
            if (dependency is ProjectDependency && dependency.path !in TEST_ONLY_MODULES) {
                projectDeps.add(dependency.path)
            }
        }
    }
    return projectDeps.sorted()
}

/** 本模块显式声明的 `androidx.core` 构件名集合（排除测试配置）。 */
private fun declaredCoreArtifacts(sub: Project): List<String> {
    val names = mutableSetOf<String>()
    for (config in sub.configurations) {
        val name = config.name
        if (name.contains("test", ignoreCase = true) ||
            name.contains("androidTest", ignoreCase = true)
        ) {
            continue
        }
        for (dependency in config.allDependencies) {
            if (dependency is ExternalModuleDependency && dependency.group == "androidx.core") {
                names.add(dependency.name)
            }
        }
    }
    return names.sorted()
}

/**
 * 只用于仪器测试、不进入生产依赖图的模块。
 *
 * `:benchmark` 是 `com.android.test` 模块：app 通过 `baselineProfile` 配置驱动它跑
 * `generateBaselineProfile`，它又通过 `targetProjectPath` 反向持有 :app 的 testedApk。
 * 这条边既不是运行期依赖，也会被环检测误判成 `:app -> :benchmark -> :app`，
 * 因此整条边（两个方向）都不参与方向校验与图生成。
 */
private val TEST_ONLY_MODULES: Set<String> = setOf(":benchmark")

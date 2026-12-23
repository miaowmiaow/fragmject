package com.miaowmiaow.convention.plugin

import org.gradle.api.Plugin
import org.gradle.api.Project
import com.miaowmiaow.convention.policy.ArchitecturePolicyLoader
import com.miaowmiaow.convention.policy.CoverageGatesPolicyLoader
import com.miaowmiaow.convention.policy.collectGuardModel
import com.miaowmiaow.convention.task.CheckArchitectureDocsTask
import com.miaowmiaow.convention.task.GraphDumpTask
import com.miaowmiaow.convention.task.GraphUpdateTask
import com.miaowmiaow.convention.task.UpdateArchitectureDocsTask
import com.miaowmiaow.convention.task.VerifyModuleDependenciesTask

/**
 * 模块依赖方向校验插件（id = "fragmject.android.dependency-guard"）。
 *
 * 在根项目注册三个任务：
 * - `verifyModuleDependencies`：遍历所有子项目的 implementation / api 等配置中的
 *   ProjectDependency，构建模块依赖图并校验方向约束（feature → core 单向、impl 不跨依赖等）；
 * - `graphDump`：把同一份依赖图渲染成 Mermaid，写到 `build/graph/dependencies.mmd`；
 * - `graphUpdate`：把图写回 `docs/graphs/dependencies.md`，供 CI 校验新鲜度。
 *
 * 图与校验共用一份采集结果（[collectGuardModel]），因此「校验用的边」与「画出来的边」
 * 不会分叉。图只负责可观测，不承担合法性判定——那仍由 `verifyModuleDependencies`
 * 与 ArchitectureTest 负责。
 *
 * 补充 Konsist 架构测试的盲区：`implementation(project(...))` 不产生源码 import
 * 时 Konsist 无法感知，本任务基于 Gradle 依赖图可捕获。
 *
 * ## 与 Configuration Cache 的关系
 * 依赖图信息（边、各模块声明的 `androidx.core` / `javax.inject`、模块目录映射）全部在**配置阶段**
 * 采集，写成任务的不可变输入；任务执行阶段只读输入与源码文件，不再访问 `Project`。
 * 因此这几个任务可以参与配置缓存——旧实现在 `doLast` 里遍历 `root.subprojects` 与
 * `configurations`，只能声明 `notCompatibleWithConfigurationCache`，只要与其它任务
 * 同批执行就会让整个配置缓存条目被丢弃。
 *
 * 采集点是 [org.gradle.api.invocation.Gradle.projectsEvaluated]：根插件 apply 时
 * 子项目尚未配置，只有全部项目配置完成后才能读到各模块最终声明的依赖。
 */
class FragmjectAndroidDependencyGuardPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        if (target != target.rootProject) return

        val guard = target.tasks.register(
            "verifyModuleDependencies",
            VerifyModuleDependenciesTask::class.java,
        ) {
            group = "verification"
            description =
                "校验模块间 Gradle 依赖方向，并禁止源码使用外部库（androidx.core / javax.inject）却依赖传递路径"
            architecturePolicyFile.set(
                target.rootProject.file(ArchitecturePolicyLoader.RELATIVE_PATH),
            )
            // 源码范围在配置阶段固定；文件内容由 Gradle 快照（相对路径参与指纹，可重定位），
            // 执行阶段只读取快照里的文件，因此不需要（也不应该）在执行期扫描 Project。
            sourceFiles.from(
                target.fileTree(target.rootDir) {
                    include("**/src/main/**/*.kt")
                    // build-logic 是独立构建，它的 src/main 不属于任何子项目
                    exclude("**/build/**", "build-logic/**")
                },
            )
        }

        val graphDump = target.tasks.register("graphDump", GraphDumpTask::class.java) {
            group = "documentation"
            description = "把模块依赖图（Mermaid）输出到 build/graph/dependencies.mmd"
            output.set(target.layout.buildDirectory.file("graph/dependencies.mmd"))
        }

        val graphUpdate = target.tasks.register("graphUpdate", GraphUpdateTask::class.java) {
            group = "documentation"
            description = "把模块依赖图写回 docs/graphs/dependencies.md（CI 校验其是否与代码一致）"
            output.set(target.layout.projectDirectory.file("docs/graphs/dependencies.md").asFile)
        }

        val architecturePolicyFile = target.rootProject.file(ArchitecturePolicyLoader.RELATIVE_PATH)
        val coveragePolicyFile = target.rootProject.file(CoverageGatesPolicyLoader.RELATIVE_PATH)
        val dependenciesPolicyDoc = target.rootProject.file("docs/dependencies-policy.md")
        val layeringDoc = target.rootProject.file("docs/layering.md")

        target.tasks.register("updateArchitectureDocs", UpdateArchitectureDocsTask::class.java) {
            group = "documentation"
            description = "把单一数据源渲染进 docs 的生成区段（依赖矩阵 / 例外表 / 覆盖率门槛）"
            this.architecturePolicyFile.set(architecturePolicyFile)
            this.coveragePolicyFile.set(coveragePolicyFile)
            this.dependenciesPolicyDoc.set(dependenciesPolicyDoc)
            this.layeringDoc.set(layeringDoc)
        }

        target.tasks.register("checkArchitectureDocs", CheckArchitectureDocsTask::class.java) {
            group = "verification"
            description = "校验 docs 生成区段与 config/*.json 一致（CI 新鲜度校验）"
            this.architecturePolicyFile.set(architecturePolicyFile)
            this.coveragePolicyFile.set(coveragePolicyFile)
            this.dependenciesPolicyDoc.set(dependenciesPolicyDoc)
            this.layeringDoc.set(layeringDoc)
        }

        target.gradle.projectsEvaluated {
            val model = collectGuardModel(target)
            guard.configure {
                moduleEdges.set(model.edges)
                declaredCoreArtifacts.set(model.declaredCoreArtifacts)
                declaredJavaxInject.set(model.declaredJavaxInject)
                moduleSourceRoots.set(model.sourceRoots)
            }
            graphDump.configure {
                moduleEdges.set(model.edges)
            }
            graphUpdate.configure {
                moduleEdges.set(model.edges)
            }
        }
    }
}
package com.example.fragmject.convention

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

/**
 * `graphDump`：把模块依赖图渲染成 Mermaid，写到 `build/graph/dependencies.mmd`。
 *
 * 只做可视化，不判定合法性（合法性由 `verifyModuleDependencies` 与 ArchitectureTest 负责）。
 * 输入与守卫任务完全相同的 `moduleEdges`，因此图不会与校验口径分叉。
 */
@CacheableTask
abstract class GraphDumpTask : DefaultTask() {

    /** 模块路径 -> 直接依赖的模块路径；与 `VerifyModuleDependenciesTask.moduleEdges` 同源。 */
    @get:Input
    abstract val moduleEdges: MapProperty<String, List<String>>

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun dump() {
        output.writeTextSafely(DependencyGraphRenderer.mermaid(moduleEdges.get().toEdgeSets()))
    }
}

/**
 * `graphUpdate`：把模块依赖图写回仓库内的 `docs/graphs/dependencies.md`。
 *
 * 单独成任务而不是塞进 `graphDump`：写仓库文件会参与 CI 的 diff 校验，
 * 与本地临时产物是两种用途，混在一起会让「产物是否入库」变得含糊。
 */
abstract class GraphUpdateTask : DefaultTask() {

    init {
        // 产物要参与 CI 的 diff 校验：即使输入未变也重写一次，
        // 否则「文件被手工改过、但任务判定 UP-TO-DATE」会让 CI 永远红、本地也修不回来。
        outputs.upToDateWhen { false }
    }

    @get:Input
    abstract val moduleEdges: MapProperty<String, List<String>>

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun update() {
        output.writeTextSafely(DependencyGraphRenderer.markdown(moduleEdges.get().toEdgeSets()))
    }
}

private fun RegularFileProperty.writeTextSafely(content: String) {
    val file = get().asFile
    file.parentFile.mkdirs()
    file.writeText(content)
}

private fun Map<String, List<String>>.toEdgeSets(): Map<String, Set<String>> =
    mapValues { (_, targets) -> targets.toSet() }

/**
 * Mermaid 渲染器（纯函数，便于 JVM 单测）。
 *
 * 确定性要求：节点与边全部排序，输出只依赖输入集合的内容，不依赖 Map 的插入顺序——
 * `graphUpdate` 的产物要进 CI 的 `git diff` 校验，任何顺序抖动都会被误判成「图过期」。
 */
internal object DependencyGraphRenderer {

    private val GROUP_ORDER = listOf("app", "core", "feature_api", "feature_impl", "other")

    private val GROUP_TITLES = mapOf(
        "app" to "app",
        "core" to "core",
        "feature_api" to "feature api",
        "feature_impl" to "feature impl",
        "other" to "other",
    )

    fun mermaid(edges: Map<String, Set<String>>): String {
        val nodes = (edges.keys + edges.values.flatten()).sorted()
        val grouped = nodes.groupBy(::groupOf)
        return buildString {
            line("%% 由 ./gradlew graphDump / graphUpdate 自动生成，请勿手工编辑")
            line("%% 边 = 各模块直接声明的 ProjectDependency（排除测试配置与 :benchmark）")
            line("graph TB")
            GROUP_ORDER.forEach groupLoop@{ group ->
                val groupNodes = grouped[group].orEmpty()
                if (groupNodes.isEmpty()) return@groupLoop
                line("  subgraph g_$group[\"${GROUP_TITLES.getValue(group)}\"]")
                groupNodes.forEach { path -> line("    ${nodeId(path)}[\"$path\"]") }
                line("  end")
            }
            edges.toSortedMap().forEach { (from, targets) ->
                targets.sorted().forEach { to -> line("  ${nodeId(from)} --> ${nodeId(to)}") }
            }
        }
    }

    fun markdown(edges: Map<String, Set<String>>): String = buildString {
        line("# 模块依赖图")
        line("")
        line("> 本文件由 `./gradlew graphUpdate` 生成，**请勿手工编辑**；CI 会校验其与模块依赖是否一致。")
        line("> 数据来源：各模块直接声明的 `ProjectDependency`，已排除测试配置与 `:benchmark`。")
        line("")
        line("<!--region graph-->")
        line("```mermaid")
        append(mermaid(edges))
        line("```")
        line("<!--endregion graph-->")
    }

    /** 模块路径按顶层语义分组：app / core / feature api / feature impl / 其它。 */
    private fun groupOf(path: String): String = when {
        path == ":app" -> "app"
        path.startsWith(":core:") -> "core"
        path.startsWith(":feature:") && path.endsWith(":api") -> "feature_api"
        path.startsWith(":feature:") && path.endsWith(":impl") -> "feature_impl"
        else -> "other"
    }

    /** Mermaid 节点 id：只保留字母数字与下划线，避免 `:` 在旧版渲染器里的兼容问题。 */
    internal fun nodeId(path: String): String = buildString {
        append("n_")
        path.removePrefix(":").forEach { ch ->
            append(if (ch.isLetterOrDigit() || ch == '_') ch else '_')
        }
    }

    /** 显式使用 `\n` 而不是 `appendLine()`：后者依赖平台行分隔符，会破坏 CI 的 diff 稳定性。 */
    private fun StringBuilder.line(text: String) {
        append(text).append('\n')
    }
}

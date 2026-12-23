package com.miaowmiaow.convention.task

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.TaskAction
import com.miaowmiaow.convention.policy.ArchitecturePolicy
import com.miaowmiaow.convention.policy.ArchitecturePolicyLoader
import com.miaowmiaow.convention.policy.CoverageGatesPolicy
import com.miaowmiaow.convention.policy.CoverageGatesPolicyLoader

/**
 * 文档生成区段的替换/读取工具。
 *
 * 约定：仓库文档中用
 * `<!-- BEGIN:GENERATED <name> -->` ... `<!-- END:GENERATED <name> -->`
 * 包裹由单一数据源生成的枚举表；标记之间的内容完全由渲染器决定，禁止手工编辑。
 */
internal object GeneratedRegions {

    fun begin(name: String): String = "<!-- BEGIN:GENERATED $name -->"

    fun end(name: String): String = "<!-- END:GENERATED $name -->"

    fun replace(text: String, name: String, content: String): String {
        val lines = text.split("\n").toMutableList()
        val beginIdx = lines.indexOfFirst { it.trim() == begin(name) }
        require(beginIdx >= 0) { "缺少生成区段起始标记：${begin(name)}" }
        val endIdx = lines.indexOfFirst { it.trim() == end(name) }
        require(endIdx > beginIdx) { "缺少生成区段结束标记或顺序错误：${end(name)}" }
        val body = content.trimEnd('\n').split("\n")
        lines.subList(beginIdx + 1, endIdx).clear()
        lines.addAll(beginIdx + 1, body)
        return lines.joinToString("\n")
    }

    fun extract(text: String, name: String): String? {
        val lines = text.split("\n")
        val beginIdx = lines.indexOfFirst { it.trim() == begin(name) }
        if (beginIdx < 0) return null
        val endIdx = lines.indexOfFirst { it.trim() == end(name) }
        if (endIdx <= beginIdx) return null
        return lines.subList(beginIdx + 1, endIdx).joinToString("\n")
    }
}

/**
 * 由单一数据源渲染文档枚举表（纯函数，便于 JVM 单测）。
 *
 * 注意：只生成「矩阵 / 例外 / 门槛」这类枚举表；决策理由与历史论述仍由文档手写。
 */
internal object ArchitectureDocRenderer {

    private fun codes(items: Collection<String>): String =
        if (items.isEmpty()) "—" else items.sorted().joinToString("、") { "`$it`" }

    private fun gateText(value: Double): String =
        if (value % 1.0 == 0.0) "%.0f%%".format(value) else "%.1f%%".format(value)

    private fun measuredText(value: Double?): String =
        if (value == null) "—" else "%.1f%%".format(value)

    private fun cell(text: String?): String =
        text?.takeIf { it.isNotBlank() }?.replace("|", "\\|") ?: "—"

    fun dependencyMatrix(policy: ArchitecturePolicy): String = buildString {
        appendLine("> 本区段由 `config/architecture-policy.json` 生成，**请勿手工编辑**；修改后运行 `./gradlew updateArchitectureDocs`。")
        appendLine()
        appendLine("**`:app` 允许依赖（`appAllowed`）**")
        appendLine()
        appendLine("| 分组 | 模块 |")
        appendLine("|---|---|")
        val appCore = policy.appAllowed.filter { it.startsWith(":core:") }
        val rows = linkedMapOf(
            "core 聚合（`appAggregates`）" to policy.appAggregates,
            "core 能力型（§6.6 登记）" to (appCore - policy.appAggregates).toSet(),
            "feature impl" to policy.appAllowed.filter { it.startsWith(":feature:") && it.endsWith(":impl") }.toSet(),
            "feature api" to policy.appAllowed.filter { it.startsWith(":feature:") && it.endsWith(":api") }.toSet(),
            "其他" to policy.appAllowed.filter { !it.startsWith(":core:") && !it.startsWith(":feature:") }.toSet(),
        )
        rows.forEach { (group, modules) -> appendLine("| $group | ${codes(modules)} |") }
        appendLine()
        appendLine("**`feature:*:impl` → `core:*` 白名单（`featureAllowedCore`）**")
        appendLine()
        appendLine(codes(policy.featureAllowedCore))
        appendLine()
        appendLine("**`feature:*:api` → `core:*` 白名单（`featureApiAllowedCore`）**")
        appendLine()
        appendLine(codes(policy.featureApiAllowedCore))
        appendLine()
        appendLine("**`core:*` → `core:*` 允许矩阵（`coreBase` ∪ `coreExceptions`）**")
        appendLine()
        appendLine("| 模块 | 允许依赖的 core 模块 | 备注 |")
        appendLine("|---|---|---|")
        val exceptions = policy.coreExceptions
        val exceptionEdges = policy.coreExceptionEdges
        policy.coreBase.keys.sorted().forEach { module ->
            val allowed = policy.coreAllowed[module].orEmpty()
            val deps = allowed.sorted().joinToString("、") { to ->
                if (module to to in exceptionEdges) "`$to`（登记例外）" else "`$to`"
            }.ifEmpty { "—" }
            val exceptionCount = exceptions.count { it.from == module }
            val remark = if (exceptionCount > 0) "含 $exceptionCount 条登记例外，见 §6.6" else "—"
            appendLine("| `$module` | $deps | $remark |")
        }
        appendLine()
        appendLine("**`:app` 聚合白名单（`appAggregates`，上限 ${policy.appAggregateCap} 条）**")
        appendLine()
        appendLine(codes(policy.appAggregates))
    }

    fun dependencyExceptions(policy: ArchitecturePolicy): String = buildString {
        appendLine("> 本区段由 `config/architecture-policy.json` 生成，**请勿手工编辑**；修改后运行 `./gradlew updateArchitectureDocs`。")
        appendLine()
        appendLine("| 例外 | 位置 | 理由 |")
        appendLine("|---|---|---|")
        policy.coreExceptions.sortedWith(compareBy({ it.from }, { it.to })).forEach { edge ->
            val from = edge.from.removePrefix(":")
            val to = edge.to.removePrefix(":")
            appendLine("| `$from` 依赖 `$to` | `config/architecture-policy.json` `coreExceptions` | ${cell(edge.reason)} |")
        }
        policy.appCapabilityReasons.keys.sorted().forEach { module ->
            val reason = policy.appCapabilityReasons.getValue(module)
            appendLine("| `app` → `${module.removePrefix(":")}` | `config/architecture-policy.json` `appCapabilityReasons` | ${cell(reason)} |")
        }
    }

    fun coverageGates(policy: CoverageGatesPolicy): String = buildString {
        appendLine("> 本区段由 `config/coverage-gates.json` 生成，**请勿手工编辑**；修改后运行 `./gradlew updateArchitectureDocs`。")
        appendLine()
        if (!policy.calibrationRule.isNullOrBlank()) {
            appendLine("定标规则：${policy.calibrationRule}")
            appendLine()
        }
        appendLine("| 模块 / 汇总 | 门槛 | 实测基准 | 说明 |")
        appendLine("|---|---|---|---|")
        policy.modules.values.sortedBy { it.module }.forEach { spec ->
            appendLine(
                "| `${spec.module}` | ${gateText(spec.gate)} | ${measuredText(spec.measured)} | ${cell(spec.note)} |",
            )
        }
        policy.aggregates.forEach { agg ->
            appendLine(
                "| ${agg.label}（`${agg.selector}`） | ${gateText(agg.gate)} | ${measuredText(agg.measured)} | ${cell(agg.note)} |",
            )
        }
    }
}

/** `updateArchitectureDocs`：把单一数据源渲染进文档的生成区段并写回文件。 */
abstract class UpdateArchitectureDocsTask : DefaultTask() {

    init {
        // 写回仓库文件：即使输入未变也重写，避免手工改过文档后因 UP-TO-DATE 无法修复
        outputs.upToDateWhen { false }
    }

    @get:InputFile
    abstract val architecturePolicyFile: RegularFileProperty

    @get:InputFile
    abstract val coveragePolicyFile: RegularFileProperty

    @get:org.gradle.api.tasks.OutputFile
    abstract val dependenciesPolicyDoc: RegularFileProperty

    @get:org.gradle.api.tasks.OutputFile
    abstract val layeringDoc: RegularFileProperty

    @TaskAction
    fun update() {
        val arch = ArchitecturePolicyLoader.load(architecturePolicyFile.get().asFile)
        val cov = CoverageGatesPolicyLoader.load(coveragePolicyFile.get().asFile)
        rewrite(
            dependenciesPolicyDoc.get().asFile,
            linkedMapOf(
                "dependency-matrix" to ArchitectureDocRenderer.dependencyMatrix(arch),
                "dependency-exceptions" to ArchitectureDocRenderer.dependencyExceptions(arch),
            ),
        )
        rewrite(
            layeringDoc.get().asFile,
            linkedMapOf(
                "dependency-matrix" to ArchitectureDocRenderer.dependencyMatrix(arch),
                "coverage-gates" to ArchitectureDocRenderer.coverageGates(cov),
            ),
        )
    }

    private fun rewrite(file: java.io.File, blocks: Map<String, String>) {
        var text = file.readText()
        blocks.forEach { (name, content) -> text = GeneratedRegions.replace(text, name, content) }
        file.writeText(text)
    }
}

/** `checkArchitectureDocs`：校验文档生成区段与配置渲染结果逐字一致（CI 新鲜度校验）。 */
abstract class CheckArchitectureDocsTask : DefaultTask() {

    @get:InputFile
    abstract val architecturePolicyFile: RegularFileProperty

    @get:InputFile
    abstract val coveragePolicyFile: RegularFileProperty

    @get:InputFile
    abstract val dependenciesPolicyDoc: RegularFileProperty

    @get:InputFile
    abstract val layeringDoc: RegularFileProperty

    @TaskAction
    fun check() {
        val arch = ArchitecturePolicyLoader.load(architecturePolicyFile.get().asFile)
        val cov = CoverageGatesPolicyLoader.load(coveragePolicyFile.get().asFile)
        val expectedByDoc = linkedMapOf(
            dependenciesPolicyDoc.get().asFile to linkedMapOf(
                "dependency-matrix" to ArchitectureDocRenderer.dependencyMatrix(arch),
                "dependency-exceptions" to ArchitectureDocRenderer.dependencyExceptions(arch),
            ),
            layeringDoc.get().asFile to linkedMapOf(
                "dependency-matrix" to ArchitectureDocRenderer.dependencyMatrix(arch),
                "coverage-gates" to ArchitectureDocRenderer.coverageGates(cov),
            ),
        )
        val problems = mutableListOf<String>()
        expectedByDoc.forEach { (file, blocks) ->
            val text = file.readText()
            blocks.forEach { (name, expected) ->
                val actual = GeneratedRegions.extract(text, name)
                when {
                    actual == null -> problems += "${file.name} 缺少生成区段标记：$name"
                    actual != expected.trimEnd('\n') -> problems += "${file.name} 的生成区段 $name 已过期"
                }
            }
        }
        if (problems.isNotEmpty()) {
            throw GradleException(
                "架构文档生成区段与配置不一致：\n" +
                    problems.joinToString("\n") { "  - $it" } +
                    "\n请运行 ./gradlew updateArchitectureDocs 并提交更新",
            )
        }
    }
}
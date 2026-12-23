package com.miaowmiaow.convention.task

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import com.miaowmiaow.convention.policy.CoverageGatesPolicy
import com.miaowmiaow.convention.policy.CoverageGatesPolicyLoader
import com.miaowmiaow.convention.policy.coverageSelectorMatches

internal data class LineCoverage(
    val covered: Int,
    val missed: Int,
) {
    val total: Int get() = covered + missed

    val percent: Double
        get() = if (total == 0) 100.0 else covered * 100.0 / total
}

/** 读取 JaCoCo XML 报告根节点下的 LINE counter（口径与报告 classDirectories 过滤一致）。 */
internal object CoverageReportParser {
    fun parseLineCoverage(xml: File): LineCoverage? {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            // JaCoCo 的 DOCTYPE 指向 report.dtd；不联网、不校验，直接忽略外部实体
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        val root = factory.newDocumentBuilder().parse(xml).documentElement
        var node: Node? = root.firstChild
        while (node != null) {
            if (node is org.w3c.dom.Element &&
                node.tagName == "counter" &&
                node.getAttribute("type") == "LINE"
            ) {
                return LineCoverage(
                    covered = node.getAttribute("covered").toInt(),
                    missed = node.getAttribute("missed").toInt(),
                )
            }
            node = node.nextSibling
        }
        return null
    }
}

/**
 * `verifyUnitTestCoverage` 的执行体。
 *
 * 输入全部来自配置阶段：
 * - [coveragePolicyFile]：`config/coverage-gates.json`（门槛、聚合规则、实测基准）；
 * - [moduleReportPaths]：所有配置了覆盖率报告任务的模块路径 → 报告 XML 相对路径；
 * - [testSourceFiles]：`core/<模块>/src/test` 下的测试源码（用于反向校验「含单测的 core 模块必须登记门槛」）；
 * - [reportFiles]：已登记模块的报告文件集合（驱动依赖与 up-to-date 判断）。
 *
 * 不访问 `Project` / `Configuration`，兼容 Configuration Cache。
 */
abstract class VerifyCoverageGatesTask : DefaultTask() {

    @get:InputFile
    abstract val coveragePolicyFile: RegularFileProperty

    /** 模块路径 -> 覆盖率报告 XML 相对仓库根目录的路径。 */
    @get:Input
    abstract val moduleReportPaths: MapProperty<String, String>

    /** `core/<模块>/src/test` 下的测试源码，用于发现未登记门槛的 core 模块。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val testSourceFiles: ConfigurableFileCollection

    /** 已登记门槛模块的报告 XML 文件（依赖关系与最新性判断用）。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val reportFiles: ConfigurableFileCollection

    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    @TaskAction
    fun verify() {
        val policyFile = coveragePolicyFile.get().asFile
        val policy = CoverageGatesPolicyLoader.load(policyFile)
        val root = rootDirectory.get().asFile
        val reportPaths = moduleReportPaths.get()

        validateRegistrations(policy, reportPaths, root)

        val attempts = mutableSetOf<String>()
        val coverageByModule = mutableMapOf<String, LineCoverage>()
        val missingReports = linkedSetOf<String>()

        fun coverageOf(module: String): LineCoverage? {
            if (module in coverageByModule) return coverageByModule[module]
            if (!attempts.add(module)) return null
            val relPath = reportPaths[module] ?: return null
            val xml = File(root, relPath)
            if (!xml.isFile) {
                missingReports += module
                return null
            }
            val parsed = CoverageReportParser.parseLineCoverage(xml)
            if (parsed == null) {
                missingReports += "$module（XML 缺少 LINE counter）"
                return null
            }
            coverageByModule[module] = parsed
            return parsed
        }

        val failures = mutableListOf<String>()

        policy.modules.keys.sorted().forEach { module ->
            val spec = policy.modules.getValue(module)
            val coverage = coverageOf(module) ?: return@forEach
            val pct = coverage.percent
            logger.lifecycle(
                "%-36s %5.1f%% (%d/%d)，门槛 %.0f%%".format(
                    module.removePrefix(":"),
                    pct,
                    coverage.covered,
                    coverage.missed,
                    spec.gate,
                ),
            )
            if (pct + 1e-9 < spec.gate) {
                failures += "覆盖率未达门槛：${module.removePrefix(":")} ${"%.1f".format(pct)}% < ${spec.gate}%"
            }
        }

        policy.aggregates.forEach { agg ->
            val matched = reportPaths.keys.filter { coverageSelectorMatches(agg.selector, it) }.sorted()
            val coverages = matched.mapNotNull { coverageOf(it) }
            if (matched.isEmpty() || coverages.size != matched.size) return@forEach
            val covered = coverages.sumOf { it.covered }
            val missed = coverages.sumOf { it.missed }
            val total = covered + missed
            val pct = if (total == 0) 100.0 else covered * 100.0 / total
            logger.lifecycle(
                "%-36s %5.1f%% (%d/%d)，门槛 %.0f%%".format(agg.label, pct, covered, missed, agg.gate),
            )
            if (pct + 1e-9 < agg.gate) {
                failures += "覆盖率未达门槛：${agg.label} ${"%.1f".format(pct)}% < ${agg.gate}%"
            }
        }

        if (missingReports.isNotEmpty()) {
            failures += "以下模块缺少覆盖率报告（请先执行 ./gradlew unitTestCoverageReport）：\n" +
                missingReports.sorted().joinToString("\n") { "  - $it" }
        }
        if (failures.isNotEmpty()) {
            throw GradleException(failures.joinToString("\n"))
        }
    }

    /** 配置完整性校验：先于报告解析执行，避免「漏登记 → 少算模块 → 假通过」。 */
    private fun validateRegistrations(
        policy: CoverageGatesPolicy,
        reportPaths: Map<String, String>,
        root: File,
    ) {
        val violations = mutableListOf<String>()

        policy.modules.keys.filter { it !in reportPaths }.sorted().forEach {
            violations += "coverage-gates.json 登记的模块不存在或未配置覆盖率报告任务：$it"
        }

        val featureImplRegex = Regex("^:feature:[^:]+:impl$")
        reportPaths.keys.filter { featureImplRegex.matches(it) }.sorted()
            .filter { it !in policy.modules }
            .forEach {
                violations += "feature 实现模块未登记覆盖率门槛（请在 config/coverage-gates.json modules 中补）：$it"
            }

        val coreWithTests = testSourceFiles.asFileTree.files.mapNotNull { file ->
            val rel = file.relativeTo(root).invariantSeparatorsPath
            val match = Regex("^core/([^/]+)/src/test/.+").matchEntire(rel) ?: return@mapNotNull null
            ":core:${match.groupValues[1]}"
        }.toSortedSet()
        coreWithTests.filter { it !in policy.modules }.forEach {
            violations += "core 模块含单测但未登记覆盖率门槛（请在 config/coverage-gates.json modules 中补）：$it"
        }

        listOf(":app", ":security").filter { it !in policy.modules }.forEach {
            violations += "必需模块未登记覆盖率门槛：$it"
        }

        policy.aggregates.forEach { agg ->
            val matched = reportPaths.keys.filter { coverageSelectorMatches(agg.selector, it) }
            if (matched.isEmpty()) {
                violations += "汇总规则 ${agg.id} 的选择器 ${agg.selector} 未匹配到任何模块（选择器失效）"
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "覆盖率门槛配置校验失败（${CoverageGatesPolicyLoader.RELATIVE_PATH}）：\n" +
                    violations.joinToString("\n") { "  - $it" },
            )
        }
    }
}

/**
 * 根项目覆盖率门槛插件（id = "fragmject.android.coverage-gate"）。
 *
 * 从 Gradle 模型自动收集所有 `unitTestCoverageReport` 任务，按 config/coverage-gates.json
 * 自动接线 dependsOn 与任务输入——新增模块不再需要在根脚本手工维护模块列表。
 */
class FragmjectAndroidCoverageGatePlugin : Plugin<Project> {
    override fun apply(target: Project) {
        if (target != target.rootProject) return
        val coveragePolicyFile = target.layout.projectDirectory.file(CoverageGatesPolicyLoader.RELATIVE_PATH)

        target.gradle.projectsEvaluated {
            val reportPaths = linkedMapOf<String, String>()
            val reportTasks = linkedMapOf<String, TaskProvider<Task>>()

            target.subprojects.forEach { sub ->
                if (!sub.buildFile.exists()) return@forEach
                val existing = sub.tasks.findByName("unitTestCoverageReport") ?: return@forEach
                val xml = sub.layout.buildDirectory
                    .file("reports/jacoco/unitTestCoverageReport/unitTestCoverageReport.xml")
                    .get()
                    .asFile
                reportPaths[sub.path] = xml.relativeTo(target.rootDir).invariantSeparatorsPath
                reportTasks[sub.path] = sub.tasks.named(existing.name)
            }

            val gateModules = target.providers.fileContents(coveragePolicyFile).asText.orNull
                ?.let { text -> runCatching { CoverageGatesPolicyLoader.parse(text).modules.keys }.getOrNull() }
                .orEmpty()

            val verify = target.tasks.register("verifyUnitTestCoverage", VerifyCoverageGatesTask::class.java) {
                group = "verification"
                description = "校验单元测试行覆盖率门槛（逻辑层口径）；任务自带各模块报告依赖"
                this.coveragePolicyFile.set(coveragePolicyFile)
                this.moduleReportPaths.set(reportPaths)
                rootDirectory.set(target.layout.projectDirectory)
                testSourceFiles.from(
                    target.fileTree(target.rootDir) {
                        include("core/*/src/test/**/*.kt", "core/*/src/test/**/*.java")
                        exclude("**/build/**")
                    },
                )
                reportFiles.from(
                    gateModules.mapNotNull { module ->
                        reportPaths[module]?.let { target.file(it) }
                    },
                )
            }
            gateModules.forEach { module ->
                reportTasks[module]?.let { provider ->
                    verify.configure { dependsOn(provider) }
                }
            }
        }
    }
}
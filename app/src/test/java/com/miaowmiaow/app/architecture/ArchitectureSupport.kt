package com.miaowmiaow.app.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.verify.assertFalse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 架构测试的共享扫描结果与辅助判定（由各主题测试类复用）。
 *
 * 拆分说明：原 `ArchitectureTest` 把 33 条规则放在一个类里（948 行）。规则本身不变，
 * 只按主题分到几个文件；共享的扫描与判定集中在这里，避免各文件重复定义。
 * 规则编号（如「规则 21」）保持不变，文档中的引用继续有效。
 */
internal object ArchitectureSupport {

    /** 只扫描 main sourceSet 的生产代码，排除 build 生成物与测试代码。 */
    val productionFiles: List<KoFileDeclaration> by lazy {
        Konsist.scopeFromProject().files.filter { it.isMainSource() }
    }

    /** 单文件行数上限，见规则 28。 */
    const val MAX_FILE_LINES = 500

    /** 接近上限的预警阈值（只输出告警，不失败）。 */
    const val WARN_FILE_LINES = 400

    /** 规则 21 allowlist 的条目数上限，见规则 21 的 allowlist 上限测试。 */
    const val APP_DATA_ALLOWLIST_CAP = 1

    /** 由项目根目录读取仓库内文件，兼容 Gradle 以模块目录为工作目录的情况。 */
    fun repoRoot(): java.io.File = generateSequence(
        java.io.File(System.getProperty("user.dir") ?: ".").absoluteFile,
    ) { it.parentFile }.first { java.io.File(it, "settings.gradle.kts").isFile }

    /** 单一数据源：config/architecture-policy.json。 */
    private val policyJson: JsonObject by lazy {
        val file = java.io.File(repoRoot(), ARCHITECTURE_POLICY_PATH)
        Json.parseToJsonElement(file.readText()).jsonObject
    }

    const val ARCHITECTURE_POLICY_PATH = "config/architecture-policy.json"

    /** `:app` 组合根允许依赖的模块白名单（来自单一数据源 `appAllowed`）。 */
    val APP_ALLOWED_DEPENDENCIES: Set<String> by lazy {
        policyJson.getValue("appAllowed").jsonArray.map { it.jsonPrimitive.content }.toSet()
    }

    /** core→core 登记例外边（来自单一数据源 `coreExceptions`）。 */
    val CORE_EXCEPTION_EDGES: Set<Pair<String, String>> by lazy {
        policyJson.getValue("coreExceptions").jsonArray.map {
            val obj = it.jsonObject
            obj.getValue("from").jsonPrimitive.content to obj.getValue("to").jsonPrimitive.content
        }.toSet()
    }

    /** 策略中登记的模块路径集合（用于与 settings.gradle.kts 做一致性校验）。 */
    val POLICY_MODULE_PATHS: Set<String> by lazy {
        policyJson.getValue("modules").jsonObject.keys
    }

    /** 规则 21 的存量例外白名单：文件名 → 允许的数据层 import（来自单一数据源）。 */
    val APP_DATA_IMPORT_ALLOWLIST: Map<String, Set<String>> by lazy {
        policyJson.getValue("appDataImportAllowlist").jsonObject.mapValues { (_, imports) ->
            imports.jsonArray.map { it.jsonPrimitive.content }.toSet()
        }
    }

    /**
     * 规则 31b allowlist 的条目数上限：只允许收缩，新增必须走 §6.6 登记。
     *
     * 没有上限时这个集合会变成「自我豁免名单」——往里加一行就能绕过登记流程，
     * 规则 31b 等于可以自己给自己开口子。与 [APP_DATA_ALLOWLIST_CAP] 同一思路。
     */
    val APP_CORE_AGGREGATE_CAP: Int by lazy {
        policyJson.getValue("appAggregateCap").jsonPrimitive.intOrNull
            ?: error("config/architecture-policy.json 缺少 appAggregateCap")
    }

    /**
     * 规则 31b：`APP_ALLOWED_DEPENDENCIES` 中属于「数据 / 运行时聚合」的 core 边。
     *
     * 这些边是 Hilt 聚合与导航装配的必需品（app 源码往往零 import），不需要逐条写理由，
     * 因此不必进 §6.6。判据是「**有没有直接使用能力**」，不是「是不是 core 模块」：
     * - 在名单内：`:app` 只是为了装配（`@Module` / 导航渲染器 / 主题包装），源码里不调用具体能力；
     * - 不在名单内（如 `:core:webview`）：`:app` 直接调用了它的能力
     *   （`webViewPool.install()`、`FishPetHost`），必须在 §6.6 登记并写理由。
     *
     * 条目数受 [APP_CORE_AGGREGATE_CAP] 约束（只允许减少）。
     */
    val APP_CORE_AGGREGATE_MODULES: Set<String> by lazy {
        policyJson.getValue("appAggregates").jsonArray.map { it.jsonPrimitive.content }.toSet()
    }

    /** 通过项目根目录读取源码文本，兼容 Gradle 以模块目录为工作目录的情况。 */
    fun readSource(file: KoFileDeclaration): String {
        val root = repoRoot()
        return java.io.File(root, file.projectPath.removePrefix("/")).readText()
    }

    /** 判断文件是否属于 main 生产源集（路径包含 `/src/main/`）。 */
    fun KoFileDeclaration.isMainSource(): Boolean = projectPath.contains("/src/main/")

    /** 断言这些文件不存在命中 [forbidden] 的 import，统一 Konsist 断言样板与失败提示。 */
    fun List<KoFileDeclaration>.assertNoImport(
        message: String,
        forbidden: (String) -> Boolean,
    ) {
        assertFalse(additionalMessage = message) { file ->
            file.hasImport { imp -> forbidden(imp.name) }
        }
    }

    fun KoFileDeclaration.isFeatureImpl(): Boolean =
        projectPath.contains("/feature/") && projectPath.contains("/impl/")

    /**
     * UI 层选择器：`core:ui`（通用组件）与 `app/pet`（漂浮宠物，2026-12 合并回 `:app`）。
     *
     * 两条约束按同一口径作用于两者——「UI 层不得下探数据层」「UI 层不得混入数据/媒体提供类 API」。
     * 抽成共用判定而不是各写一份路径判断，是为了以后调整宠物位置时不再漏一处
     * （宠物迁移时正因此差点让规则 11 / 23 对宠物静默失效）。
     *
     * 允许依赖不同：`core:ui` 另有 model / domain 两条登记例外；`app/pet` 目前仅使用 designsystem。
     */
    fun KoFileDeclaration.isUiLayerFile(): Boolean =
        projectPath.contains("/core/ui/") || projectPath.contains("/app/pet/")

    fun KoFileDeclaration.isFeatureApi(): Boolean =
        projectPath.contains("/feature/") && projectPath.contains("/api/")

    fun KoFileDeclaration.featureName(): String? {
        val marker = "/feature/"
        val idx = projectPath.indexOf(marker)
        if (idx < 0) return null
        return projectPath.substring(idx + marker.length).substringBefore("/")
    }

    /**
     * 判定文件是否 import 了其他 feature 的 api 类（5 段包名，如 NavKey）。
     * 包名 `com.miaowmiaow.feature.<name>.<Class>` 共 5 段，其中 segments[3] 为 feature 名。
     */
    fun KoFileDeclaration.hasOtherFeatureApiImport(): Boolean {
        val own = featureName() ?: return false
        val prefix = "com.miaowmiaow.feature."
        return hasImport { imp ->
            if (!imp.name.startsWith(prefix)) return@hasImport false
            val segments = imp.name.split(".")
            segments.size == 5 && segments[3] != own
        }
    }

    /**
     * 判定文件是否 import 了其他 feature 的 impl 类（6+ 段包名）。
     * api 模块类无子包（5 段），impl 模块类带子包（如 `..feature.<name>.nav.Xxx`，6+ 段）。
     */
    fun KoFileDeclaration.hasOtherFeatureImplImport(): Boolean {
        val own = featureName() ?: return false
        val prefix = "com.miaowmiaow.feature."
        return hasImport { imp ->
            if (!imp.name.startsWith(prefix)) return@hasImport false
            val segments = imp.name.split(".")
            segments.size > 5 && segments[3] != own
        }
    }

    /**
     * 判定文件是否 import 了任何 feature impl 类（6+ 段包名）。
     * 用于「feature:*:api 不得依赖 feature:*:impl」规则：api 模块自身不含 impl 子包，
     * 任何 >5 段的 feature 导入都是对 impl 的反向依赖，因此不区分 own。
     */
    fun KoFileDeclaration.hasFeatureImplImport(): Boolean {
        val prefix = "com.miaowmiaow.feature."
        return hasImport { imp ->
            imp.name.startsWith(prefix) && imp.name.split(".").size > 5
        }
    }

    private const val PROJECT_ROOT = "com.miaowmiaow"

    private val appDataPackages = listOf("network", "database", "data.repository", "data.contract")
        .map { "$PROJECT_ROOT.core.$it." }

    fun isAppDataReference(name: String): Boolean = appDataPackages.any { name.startsWith(it) }

    fun KoFileDeclaration.appDataImports(): List<String> = imports
        .map { if (it.isWildcard) "${it.name}.*" else it.name }
        .filter(::isAppDataReference)

    fun unregisteredAppDataReferences(fileName: String, references: List<String>): List<String> {
        val allowedReferences = APP_DATA_IMPORT_ALLOWLIST[fileName].orEmpty()
        return references.filterNot { it in allowedReferences }
    }

    /** ASCII 标识符字符（与 `[A-Za-z0-9_]` 一致），FQN 分段判定用。 */
    private fun isFqnSegmentChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_'

    /**
     * 去掉注释、字符串与 import/package 行，避免把文档示例或字符串内容误判为代码引用。
     *
     * 使用逐字符状态机而不是正则：`"(?:\\.|[^"\\])*"` 这类带嵌套量词的模式在
     * Java 正则引擎里按字符递归，遇到较长字符串字面量（几百字符以上）或较小线程栈时
     * 会抛 [StackOverflowError]（CI 曾因此在规则 35 崩掉）。
     */
    fun codeOnly(source: String): String = buildString(source.length) {
        var i = 0
        val n = source.length
        while (i < n) {
            when (// 块注释（与旧正则一致：匹配到最近的 */）
                val c = source[i]) {
                '/' if i + 1 < n && source[i + 1] == '*' -> {
                    i += 2
                    while (i + 1 < n && !(source[i] == '*' && source[i + 1] == '/')) i++
                    i = if (i + 1 < n) i + 2 else n
                }
                // 行注释
                '/' if i + 1 < n && source[i + 1] == '/' -> {
                    i += 2
                    while (i < n && source[i] != '\n') i++
                }
                // Kotlin 原始字符串 """..."""
                '"' if i + 2 < n && source[i + 1] == '"' && source[i + 2] == '"' -> {
                    append("\"\"")
                    i += 3
                    while (i < n) {
                        if (source[i] == '"' && i + 2 < n &&
                            source[i + 1] == '"' && source[i + 2] == '"'
                        ) {
                            i += 3
                            break
                        }
                        i++
                    }
                }
                // 普通字符串字面量（保留转义语义）
                '"' -> {
                    append("\"\"")
                    i++
                    while (i < n) {
                        when {
                            source[i] == '\\' -> i += 2
                            source[i] == '"' -> {
                                i++
                                break
                            }

                            source[i] == '\n' -> break
                            else -> i++
                        }
                    }
                }
                // 字符字面量整体跳过，避免内部的引号被误判为字符串起点
                '\'' -> {
                    append(c)
                    i++
                    while (i < n) {
                        val ch = source[i]
                        append(ch)
                        i++
                        if (ch == '\\' && i < n) {
                            append(source[i])
                            i++
                        } else if (ch == '\'' || ch == '\n') {
                            break
                        }
                    }
                }

                else -> {
                    append(c)
                    i++
                }
            }
        }
    }.lineSequence()
        .filterNot { line ->
            val trimmed = line.trimStart()
            trimmed.startsWith("import ") || trimmed.startsWith("package ")
        }
        .joinToString("\n")

    /** 从 [start] 处的 [root] 起消费连续 `.segment`，要求至少一个分段。 */
    private fun matchDottedReference(text: String, start: Int, root: String): String? {
        if (!text.startsWith(root, start)) return null
        var i = start + root.length
        if (i >= text.length || text[i] != '.') return null
        val matched = StringBuilder(root)
        while (i < text.length && text[i] == '.') {
            var j = i + 1
            while (j < text.length && isFqnSegmentChar(text[j])) j++
            if (j == i + 1) break
            matched.append(text, i, j)
            i = j
        }
        return if (matched.length > root.length) matched.toString() else null
    }

    /**
     * 线性扫描 FQN（替代 `\bprefix(?:\.[A-Za-z0-9_]+)+` 正则）。
     *
     * 与旧正则语义对齐：左边界为 `\b`（前一个字符不是标识符字符），左到右非重叠匹配，
     * 根前缀后必须至少跟一个 `.segment`。
     */
    private fun findDottedReferences(text: String, roots: List<String>): List<String> {
        val result = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            val prevIsSegment = i > 0 && isFqnSegmentChar(text[i - 1])
            if (isFqnSegmentChar(text[i]) && !prevIsSegment) {
                val matched = roots.firstNotNullOfOrNull { root -> matchDottedReference(text, i, root) }
                if (matched != null) {
                    result += matched
                    i += matched.length
                    continue
                }
            }
            i++
        }
        return result
    }

    fun findProjectFqnReferences(source: String): List<String> =
        findDottedReferences(codeOnly(source), listOf(PROJECT_ROOT))

    fun findAndroidFqnReferences(source: String): List<String> =
        findDottedReferences(codeOnly(source), listOf("android", "androidx.compose"))

    fun KoFileDeclaration.fullyQualifiedProjectReferences(): List<String> =
        findProjectFqnReferences(readSource(this))

    fun KoFileDeclaration.fullyQualifiedAndroidReferences(): List<String> =
        findAndroidFqnReferences(readSource(this))
}

package com.example.fragmject.convention

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * 模块依赖治理的单一数据源模型（对应仓库根目录 `config/architecture-policy.json`）。
 *
 * 这里只做声明式数据承载与完整性校验，不包含判定逻辑；判定仍在 [checkRule] / [detectCycles]。
 * 守卫任务、build-logic 单测、app 架构测试与文档生成任务都读取同一份配置。
 */
internal data class ModuleSpec(
    val kind: String,
    val packagePrefix: String,
)

internal data class CoreExceptionEdge(
    val from: String,
    val to: String,
    val reason: String,
)

internal data class ArchitecturePolicy(
    val schemaVersion: Int,
    val modules: Map<String, ModuleSpec>,
    val appAllowed: Set<String>,
    val featureAllowedCore: Set<String>,
    val featureApiAllowedCore: Set<String>,
    val coreBase: Map<String, Set<String>>,
    val coreExceptions: List<CoreExceptionEdge>,
    val appAggregates: Set<String>,
    val appAggregateCap: Int,
    val appCapabilityReasons: Map<String, String>,
    val appDataImportAllowlist: Map<String, Set<String>>,
) {
    /** 守卫判定使用的 core 允许矩阵：常规边 ∪ 登记例外。 */
    val coreAllowed: Map<String, Set<String>> by lazy {
        val merged = mutableMapOf<String, MutableSet<String>>()
        coreBase.forEach { (from, tos) -> merged.getOrPut(from) { mutableSetOf() }.addAll(tos) }
        coreExceptions.forEach { edge -> merged.getOrPut(edge.from) { mutableSetOf() }.add(edge.to) }
        merged.mapValues { (_, tos) -> tos.toSet() }
    }

    val coreExceptionEdges: Set<Pair<String, String>>
        get() = coreExceptions.map { it.from to it.to }.toSet()

    val coreModules: Set<String>
        get() = modules.filterValues { it.kind == "core" }.keys
}

internal object ArchitecturePolicyLoader {

    const val RELATIVE_PATH = "config/architecture-policy.json"

    private const val SYSTEM_PROPERTY = "fragmject.architecturePolicy"

    private val defaultPolicy: ArchitecturePolicy by lazy {
        val override = System.getProperty(SYSTEM_PROPERTY)?.takeIf { it.isNotBlank() }
        val file = if (override != null) {
            File(override)
        } else {
            val root = generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
                .firstOrNull { File(it, "settings.gradle.kts").isFile }
                ?: error("未找到仓库根目录（settings.gradle.kts），无法定位 $RELATIVE_PATH")
            File(root, RELATIVE_PATH)
        }
        load(file)
    }

    /** 读取并校验配置；此处依赖系统属性定位仓库文件，仅供单测 / 兜底使用。 */
    fun loadDefault(): ArchitecturePolicy = defaultPolicy

    /** 读取并校验指定配置文件，校验失败抛出 [IllegalArgumentException] 并列出全部问题。 */
    fun load(file: File): ArchitecturePolicy {
        require(file.isFile) { "架构策略配置不存在：${file.absolutePath}" }
        val policy = parse(file.readText())
        val errors = policy.validate()
        require(errors.isEmpty()) {
            "架构策略配置无效（${file.name}）：\n" + errors.joinToString("\n") { "  - $it" }
        }
        return policy
    }

    /** 纯文本解析（便于 JVM 单测直接构造输入）。 */
    fun parse(text: String): ArchitecturePolicy {        val root = Json.parseToJsonElement(text).jsonObject
        val modules = root.obj("modules").mapValues { (path, spec) ->
            val obj = spec.jsonObject
            ModuleSpec(
                kind = obj.requiredString("kind"),
                packagePrefix = obj.requiredString("package"),
            ).also { require(path.startsWith(":")) { "模块路径必须以冒号开头：$path" } }
        }
        val coreBase = root.obj("coreBase").mapValues { (_, deps) ->
            deps.jsonArray.map { it.string("coreBase[]") }.toSet()
        }
        val coreExceptions = root.array("coreExceptions").map { element ->
            val obj = element.jsonObject
            CoreExceptionEdge(
                from = obj.requiredString("from"),
                to = obj.requiredString("to"),
                reason = obj.requiredString("reason"),
            )
        }
        val appCapabilityReasons = root.obj("appCapabilityReasons").mapValues { (_, reason) ->
            reason.string("appCapabilityReasons[]")
        }
        val appDataImportAllowlist = root.obj("appDataImportAllowlist").mapValues { (_, imports) ->
            imports.jsonArray.map { it.string("appDataImportAllowlist[]") }.toSet()
        }
        return ArchitecturePolicy(
            schemaVersion = root.requiredInt("schemaVersion"),
            modules = modules,
            appAllowed = root.stringSet("appAllowed"),
            featureAllowedCore = root.stringSet("featureAllowedCore"),
            featureApiAllowedCore = root.stringSet("featureApiAllowedCore"),
            coreBase = coreBase,
            coreExceptions = coreExceptions,
            appAggregates = root.stringSet("appAggregates"),
            appAggregateCap = root.requiredInt("appAggregateCap"),
            appCapabilityReasons = appCapabilityReasons,
            appDataImportAllowlist = appDataImportAllowlist,
        )
    }

}

/** 完整性校验：任何跨字段引用失效都必须在加载期暴露，避免守卫运行时静默放行。 */
internal fun ArchitecturePolicy.validate(): List<String> {
        val errors = mutableListOf<String>()
        fun checkModules(entries: Collection<String>, label: String) {
            entries.filter { it !in modules }.sorted().forEach { errors += "$label 引用了未登记模块：$it" }
        }
        fun checkCore(entries: Collection<String>, label: String) {
            entries.filter { it !in modules }.sorted().forEach { errors += "$label 引用了未登记模块：$it" }
            entries.filter { it in modules && !it.startsWith(":core:") }.sorted()
                .forEach { errors += "$label 只能引用 core 模块：$it" }
        }

        if (schemaVersion != 1) errors += "schemaVersion 必须为 1（当前 $schemaVersion）"
        if (modules.isEmpty()) errors += "modules 不能为空"
        modules.forEach { (path, spec) ->
            if (spec.kind.isBlank()) errors += "$path 的 kind 为空"
            if (spec.packagePrefix.isBlank()) errors += "$path 的 package 为空"
        }
        checkModules(appAllowed, "appAllowed")
        checkCore(featureAllowedCore, "featureAllowedCore")
        checkCore(featureApiAllowedCore, "featureApiAllowedCore")
        coreBase.keys.forEach { if (it !in modules) errors += "coreBase 引用了未登记模块：$it" }
        checkCore(coreBase.values.flatten(), "coreBase")
        val matrixCoreModules = modules.filterValues { it.kind == "core" }.keys
        (matrixCoreModules - coreBase.keys).sorted().forEach { errors += "core 模块未在 coreBase 登记：$it" }
        (coreBase.keys - matrixCoreModules).sorted().forEach { errors += "coreBase 包含非 core 模块：$it" }

        val seenExceptions = mutableSetOf<Pair<String, String>>()
        coreExceptions.forEach { edge ->
            if (edge.from !in modules || edge.to !in modules) {
                errors += "coreExceptions 引用了未登记模块：${edge.from} -> ${edge.to}"
            } else if (!edge.from.startsWith(":core:") || !edge.to.startsWith(":core:")) {
                errors += "coreExceptions 只能登记 core→core 边：${edge.from} -> ${edge.to}"
            }
            if (edge.from == edge.to) errors += "coreExceptions 不能登记自环：${edge.from}"
            if (edge.reason.isBlank()) errors += "coreExceptions ${edge.from} -> ${edge.to} 缺少 reason"
            if (edge.to in coreBase[edge.from].orEmpty()) {
                errors += "coreExceptions ${edge.from} -> ${edge.to} 已属 coreBase 常规边，不应重复登记"
            }
            if (!seenExceptions.add(edge.from to edge.to)) {
                errors += "coreExceptions 重复登记：${edge.from} -> ${edge.to}"
            }
        }

        checkModules(appAggregates, "appAggregates")
        if (!appAllowed.containsAll(appAggregates)) {
            errors += "appAggregates 必须是 appAllowed 的子集，超出项：${(appAggregates - appAllowed).sorted()}"
        }
        appAggregates.filter { !it.startsWith(":core:") }.sorted()
            .forEach { errors += "appAggregates 只能包含 core 模块：$it" }
        if (appAggregates.size > appAggregateCap) {
            errors += "appAggregates 条目数 ${appAggregates.size} 超过上限 $appAggregateCap"
        }
        val appCoreEdges = appAllowed.filter { it.startsWith(":core:") }
        val capabilityEdges = appCoreEdges - appAggregates
        val missingReasons = (capabilityEdges - appCapabilityReasons.keys).sorted()
        if (missingReasons.isNotEmpty()) {
            errors += "app 能力型 core 边缺少 appCapabilityReasons 说明：$missingReasons"
        }
        val staleReasons = (appCapabilityReasons.keys - capabilityEdges).sorted()
        if (staleReasons.isNotEmpty()) {
            errors += "appCapabilityReasons 包含非能力型边或未在 appAllowed 的模块：$staleReasons"
        }
        appCapabilityReasons.forEach { (module, reason) ->
            if (reason.isBlank()) errors += "appCapabilityReasons[$module] 不能为空"
        }
        if (appDataImportAllowlist.isEmpty()) errors += "appDataImportAllowlist 不能为空（当前规则 21 白名单）"
        appDataImportAllowlist.forEach { (file, imports) ->
            if (file.isBlank()) errors += "appDataImportAllowlist 存在空文件名"
            if (imports.isEmpty()) errors += "appDataImportAllowlist[$file] 不能为空"
            imports.filter { it.isBlank() }.forEach { errors += "appDataImportAllowlist[$file] 存在空 import" }
        }
    return errors
}

private fun JsonObject.obj(key: String): JsonObject =
    this[key]?.takeIf { it is JsonObject }?.jsonObject ?: error("缺少对象字段: $key")

private fun JsonObject.array(key: String): JsonArray =
    this[key]?.takeIf { it is JsonArray }?.jsonArray ?: error("缺少数组字段: $key")

private fun JsonObject.stringSet(key: String): Set<String> =
    array(key).map { it.string(key) }.toSet()

private fun JsonElement.string(label: String): String =
    (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        ?: error("$label 必须是非空字符串")

private fun JsonObject.requiredString(key: String): String = this[key]?.string(key) ?: error("缺少字段: $key")

private fun JsonObject.requiredInt(key: String): Int =
    (this[key] as? JsonPrimitive)?.intOrNull ?: error("缺少整数字段: $key")

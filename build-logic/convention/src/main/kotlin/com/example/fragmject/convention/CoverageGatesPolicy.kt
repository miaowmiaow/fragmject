package com.example.fragmject.convention

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File

/**
 * 单元测试覆盖率门槛的单一数据源模型（`config/coverage-gates.json`）。
 *
 * 门槛值、实测基准与重校说明集中在这里；`verifyUnitTestCoverage` 读取它做校验，
 * 文档中的门槛表由 `updateArchitectureDocs` 从同一份数据生成。
 */
internal data class CoverageGateSpec(
    val module: String,
    val gate: Double,
    val measured: Double?,
    val note: String?,
)

internal data class CoverageAggregateSpec(
    val id: String,
    val label: String,
    val selector: String,
    val gate: Double,
    val measured: Double?,
    val note: String?,
)

internal data class CoverageGatesPolicy(
    val schemaVersion: Int,
    val calibrationRule: String?,
    val modules: Map<String, CoverageGateSpec>,
    val aggregates: List<CoverageAggregateSpec>,
) {
    fun validate(): List<String> {
        val errors = mutableListOf<String>()
        if (schemaVersion != 1) errors += "schemaVersion 必须为 1（当前 $schemaVersion）"
        if (modules.isEmpty()) errors += "modules 不能为空"
        modules.forEach { (module, spec) ->
            if (!module.startsWith(":")) errors += "模块路径必须以冒号开头：$module"
            if (spec.gate !in 0.0..100.0) errors += "$module 的 gate 必须在 0..100：${spec.gate}"
            spec.measured?.let {
                if (it !in 0.0..100.0) errors += "$module 的 measured 必须在 0..100：$it"
            }
            if (spec.note?.isBlank() == true) errors += "$module 的 note 不能为空白"
        }
        val ids = mutableSetOf<String>()
        aggregates.forEach { agg ->
            if (agg.id.isBlank()) errors += "aggregate id 不能为空"
            if (!ids.add(agg.id)) errors += "aggregate id 重复：${agg.id}"
            if (agg.label.isBlank()) errors += "aggregate ${agg.id} 的 label 不能为空"
            if (agg.selector.isBlank()) errors += "aggregate ${agg.id} 的 selector 不能为空"
            if (agg.gate !in 0.0..100.0) errors += "aggregate ${agg.id} 的 gate 必须在 0..100：${agg.gate}"
            if (agg.note?.isBlank() == true) errors += "aggregate ${agg.id} 的 note 不能为空白"
        }
        return errors
    }
}

internal object CoverageGatesPolicyLoader {

    const val RELATIVE_PATH = "config/coverage-gates.json"

    private const val SYSTEM_PROPERTY = "fragmject.coverageGates"

    private val defaultPolicy: CoverageGatesPolicy by lazy {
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

    fun loadDefault(): CoverageGatesPolicy = defaultPolicy

    fun load(file: File): CoverageGatesPolicy {
        require(file.isFile) { "覆盖率门槛配置不存在：${file.absolutePath}" }
        val policy = parse(file.readText())
        val errors = policy.validate()
        require(errors.isEmpty()) {
            "覆盖率门槛配置无效（${file.name}）：\n" + errors.joinToString("\n") { "  - $it" }
        }
        return policy
    }

    fun parse(text: String): CoverageGatesPolicy {
        val root = Json.parseToJsonElement(text).jsonObject
        val modules = root.getValue("modules").jsonObject.mapValues { (module, element) ->
            val obj = element.jsonObject
            CoverageGateSpec(
                module = module,
                gate = obj.requiredDouble("gate"),
                measured = obj.optionalDouble("measured"),
                note = obj.optionalString("note"),
            )
        }
        val aggregates = root.getValue("aggregates").jsonArray.map { element ->
            val obj = element.jsonObject
            CoverageAggregateSpec(
                id = obj.requiredString("id"),
                label = obj.requiredString("label"),
                selector = obj.requiredString("selector"),
                gate = obj.requiredDouble("gate"),
                measured = obj.optionalDouble("measured"),
                note = obj.optionalString("note"),
            )
        }
        return CoverageGatesPolicy(
            schemaVersion = (root.getValue("schemaVersion") as JsonPrimitive).intOrNull
                ?: error("schemaVersion 必须为整数"),
            calibrationRule = root["calibrationRule"]?.let { (it as? JsonPrimitive)?.contentOrNull },
            modules = modules,
            aggregates = aggregates,
        )
    }
}

/** 汇总选择器：支持 `*` 通配（如 `:feature:*:impl` 匹配所有 feature 实现模块）。 */
internal fun coverageSelectorMatches(selector: String, modulePath: String): Boolean {
    val regex = Regex(
        "^" + selector.split("*").joinToString(".*") { Regex.escape(it) } + "$",
    )
    return regex.matches(modulePath)
}

private fun kotlinx.serialization.json.JsonObject.requiredString(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        ?: error("缺少非空字符串字段: $key")

private fun kotlinx.serialization.json.JsonObject.requiredDouble(key: String): Double =
    (this[key] as? JsonPrimitive)?.doubleOrNull ?: error("缺少数值字段: $key")

private fun kotlinx.serialization.json.JsonObject.optionalDouble(key: String): Double? =
    (this[key] as? JsonPrimitive)?.doubleOrNull

private fun kotlinx.serialization.json.JsonObject.optionalString(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

package com.miaowmiaow.convention

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import com.miaowmiaow.convention.policy.ArchitecturePolicy
import com.miaowmiaow.convention.policy.ArchitecturePolicyLoader
import com.miaowmiaow.convention.policy.CoverageGatesPolicyLoader
import com.miaowmiaow.convention.policy.checkRule
import com.miaowmiaow.convention.policy.coverageSelectorMatches
import com.miaowmiaow.convention.policy.validate
import com.miaowmiaow.convention.task.ArchitectureDocRenderer
import com.miaowmiaow.convention.task.GeneratedRegions

/**
 * 单一数据源（config/architecture-policy.json、config/coverage-gates.json）的完整性单测：
 * 配置引用有效、模块集合与 settings.gradle.kts 一致、判定引擎确实从配置读取。
 */
class ArchitecturePolicyTest {

    private val repoRoot: File
        get() = File(System.getProperty("fragmject.repoRoot") ?: error("缺少 fragmject.repoRoot"))

    private val policy: ArchitecturePolicy
        get() = ArchitecturePolicyLoader.load(
            File(System.getProperty("fragmject.architecturePolicy") ?: error("缺少 fragmject.architecturePolicy")),
        )

    @Test
    fun `仓库中的架构策略可加载且通过完整性校验`() {
        val loaded = policy
        assertTrue(loaded.validate().isEmpty())
        assertTrue(loaded.coreModules.isNotEmpty())
        assertEquals(loaded.coreModules, loaded.coreBase.keys)
    }

    @Test
    fun `策略模块集合与 settings 中 include 的模块完全一致`() {
        val settings = File(repoRoot, "settings.gradle.kts").readText()
        val included = Regex("""include\("(:[^"]+)"\)""").findAll(settings)
            .map { it.groupValues[1] }
            .toSet()
        assertTrue("未从 settings.gradle.kts 解析到任何 include", included.isNotEmpty())
        assertEquals(
            "config/architecture-policy.json 的 modules 与 settings.gradle.kts include 列表不一致",
            included,
            policy.modules.keys,
        )
    }

    @Test
    fun `app 能力型 core 边均有登记理由且与聚合白名单互补`() {
        val loaded = policy
        val capability = (loaded.appAllowed.filter { it.startsWith(":core:") } - loaded.appAggregates).toSet()
        assertEquals(capability, loaded.appCapabilityReasons.keys)
        assertTrue(loaded.appCapabilityReasons.values.none { it.isBlank() })
        assertTrue(loaded.appAggregates.size <= loaded.appAggregateCap)
    }

    @Test
    fun `判定引擎读取传入的 policy 而不是隐藏副本`() {
        val baseline = policy
        assertNull(checkRule(":feature:auth:impl", ":core:domain", baseline))

        val narrowed = baseline.copy(featureAllowedCore = baseline.featureAllowedCore - ":core:domain")
        assertNotNull(checkRule(":feature:auth:impl", ":core:domain", narrowed))

        val noException = baseline.copy(coreExceptions = baseline.coreExceptions.filterNot { it.from == ":core:ui" && it.to == ":core:model" })
        assertNotNull(checkRule(":core:ui", ":core:model", noException))
    }

    @Test
    fun `配置校验能发现未知模块与缺失 reason`() {
        val baseline = policy
        val unknown = baseline.copy(appAllowed = baseline.appAllowed + ":core:not-real")
        assertTrue(unknown.validate().any { it.contains(":core:not-real") })

        val blankReason = baseline.copy(
            coreExceptions = baseline.coreExceptions.map { it.copy(reason = "") },
        )
        assertTrue(blankReason.validate().any { it.contains("缺少 reason") })
    }

    @Test
    fun `覆盖率门槛配置可加载且与 feature 汇总选择器匹配`() {
        val coverage = CoverageGatesPolicyLoader.load(
            File(System.getProperty("fragmject.coverageGates") ?: error("缺少 fragmject.coverageGates")),
        )
        assertTrue(coverage.validate().isEmpty())
        assertTrue(coverage.modules.containsKey(":app"))
        assertTrue(coverage.modules.containsKey(":security"))
        val featureImpls = coverage.modules.keys.filter { it.startsWith(":feature:") && it.endsWith(":impl") }
        assertEquals(11, featureImpls.size)
        val aggregate = coverage.aggregates.single { it.id == "feature-impl" }
        assertEquals(featureImpls.toSet(), featureImpls.filter { coverageSelectorMatches(aggregate.selector, it) }.toSet())
        assertTrue(featureImpls.all { coverageSelectorMatches(aggregate.selector, it) })
    }

    @Test
    fun `文档渲染器输出矩阵例外与门槛并可由区段替换还原`() {
        val arch = policy
        val coverage = CoverageGatesPolicyLoader.loadDefault()
        val matrix = ArchitectureDocRenderer.dependencyMatrix(arch)
        assertTrue(matrix.contains("`:core:ui`"))
        assertTrue(matrix.contains("登记例外"))
        val exceptions = ArchitectureDocRenderer.dependencyExceptions(arch)
        assertTrue(exceptions.contains("`core:database` 依赖 `core:domain`"))
        assertTrue(exceptions.contains("`app` → `core:webview`"))
        val gates = ArchitectureDocRenderer.coverageGates(coverage)
        assertTrue(gates.contains("`:core:domain`"))
        assertTrue(gates.contains("94%"))

        val doc = "head\n${GeneratedRegions.begin("demo")}\nold\n${GeneratedRegions.end("demo")}\ntail\n"
        val replaced = GeneratedRegions.replace(doc, "demo", "new\ncontent")
        assertEquals("new\ncontent", GeneratedRegions.extract(replaced, "demo"))
        assertTrue(replaced.startsWith("head\n"))
        assertTrue(replaced.endsWith("tail\n"))
    }
}
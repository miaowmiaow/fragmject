package com.miaowmiaow.convention

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import com.miaowmiaow.convention.policy.ComposeStabilityConfigValidator
import com.miaowmiaow.convention.policy.validate

/**
 * Compose 稳定性配置双向校验：
 * - core/model 中稳定的 data class 必须登记到 compose_stability_config.conf；
 * - 排除清单中的类必须真实存在且不能与配置同时出现；
 * - 注释、字符串、注解、继承可变基类、可变集合/字段不会被误判。
 */
class ComposeStabilityConfigValidatorTest {

    private val repoRoot: File
        get() = File(System.getProperty("fragmject.repoRoot") ?: error("缺少 fragmject.repoRoot"))

    @Test
    fun `current repository model and config are consistent`() {
        val modelDir = File(repoRoot, "core/model/src/main")
        val sources = modelDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .associate { it.relativeTo(repoRoot).invariantSeparatorsPath to it.readText() }
        val configured = File(repoRoot, "compose_stability_config.conf").readLines()

        val result = ComposeStabilityConfigValidator.validate(sources, configured)

        assertTrue(result.errorMessage(), result.isValid)
    }

    @Test
    fun `reports stable data classes missing from config including recursive and collection fields`() {
        val source = """
            package p

            data class Stable(val name: String, val tags: List<Tag>? = null)
            data class Tag(val id: Long)
            data class Tree(val children: List<Tree>? = null)
        """.trimIndent()

        val result = validate(source, configured = listOf("p.Tag"))

        assertFalse(result.isValid)
        assertEquals(listOf("p.Stable", "p.Tree"), result.missingStableTypes)
        assertTrue(result.ghostConfiguredTypes.isEmpty())
        assertTrue(result.errorMessage().contains("p.Stable"))
    }

    @Test
    fun `ignores mutable inherited collection and unknown field types`() {
        val source = """
            package p

            open class Base(val a: String, var mutable: String = "")
            data class Child(val x: String) : Base()
            data class Holder(val base: Base?)
            data class DirectVar(val x: String, var y: Int)
            data class BodyVar(val x: String) { var hidden: String = "" }
            data class MutableCollection(val items: MutableList<String>)
            data class AnyField(val value: Any?)
            data class UnknownField(val value: Other)
        """.trimIndent()

        val result = validate(
            source,
            configured = emptyList(),
            excluded = mapOf("p.Base" to "open class with var"),
        )

        assertTrue(result.errorMessage(), result.isValid)
    }

    @Test
    fun `detects stale exclusion entries and exclusion conflicts with config`() {
        val source = """
            package p
            data class Stable(val x: String)
        """.trimIndent()

        val result = validate(
            source,
            configured = listOf("p.Stable"),
            excluded = mapOf("p.Stable" to "conflict", "p.Gone" to "stale"),
        )

        assertFalse(result.isValid)
        assertEquals(listOf("p.Gone"), result.staleExcludedTypes)
        assertEquals(listOf("p.Stable"), result.conflictingExcludedTypes)
        assertTrue(result.missingStableTypes.isEmpty())
        assertTrue(result.ghostConfiguredTypes.isEmpty())
    }

    @Test
    fun `reports ghost configured classes`() {
        val source = """
            package p
            data class Stable(val x: String)
        """.trimIndent()

        val result = validate(source, configured = listOf("p.Stable", "p.Ghost"), excluded = emptyMap())

        assertFalse(result.isValid)
        assertEquals(listOf("p.Ghost"), result.ghostConfiguredTypes)
        assertTrue(result.missingStableTypes.isEmpty())
    }

    @Test
    fun `parses annotations comments strings and nullable maps without false positives`() {
        val source = """
            package p

            /**
             * data class CommentedOut(val x: String)
             * var fakeProperty: String = ""
             */
            // data class LineComment(val x: String)

            data class Hot @JvmOverloads constructor(
                @Suppress("unused") val text: String = "comma, ) { var fake",
                val mapping: Map<String, List<Int>>? = null,
            )
        """.trimIndent()

        val result = validate(source, configured = listOf("p.Hot"), excluded = emptyMap())

        assertTrue(result.errorMessage(), result.isValid)
    }

    private fun validate(
        source: String,
        configured: List<String>,
        excluded: Map<String, String> = emptyMap(),
    ): ComposeStabilityConfigValidator.ValidationResult =
        ComposeStabilityConfigValidator.validate(
            sourceFiles = mapOf("core/model/src/main/Test.kt" to source),
            configuredTypes = configured,
            excludedTypes = excluded,
        )
}
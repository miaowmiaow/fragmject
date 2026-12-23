package com.miaowmiaow.convention

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.miaowmiaow.convention.task.DependencyGraphRenderer

/**
 * 依赖图渲染的纯 JVM 单测。
 *
 * 关键不变量：
 * 1. 图里出现的边集合与输入（守卫采集的 `moduleEdges`）完全一致，不多不少；
 * 2. 输出与 Map 插入顺序无关（`graphUpdate` 要进 CI 的 diff 校验，顺序抖动会误报过期）；
 * 3. 分组符合 `:app` / `:core:*` / `feature api` / `feature impl` / 其它的约定。
 */
class DependencyGraphTest {

    private val edges: Map<String, Set<String>> = linkedMapOf(
        ":app" to setOf(":core:data-repository", ":core:webview", ":feature:home:impl", ":feature:home:api"),
        ":core:data-repository" to setOf(":core:domain"),
        ":core:domain" to setOf(":core:model"),
        ":core:model" to emptySet(),
        ":core:designsystem" to emptySet(),
        ":core:ui" to setOf(":core:designsystem"),
        ":core:webview" to setOf(":core:designsystem"),
        ":feature:home:impl" to setOf(":core:ui"),
        ":feature:home:api" to setOf(":core:navigation-contract"),
        ":core:navigation-contract" to emptySet(),
        ":security" to emptySet(),
    )

    @Test
    fun `节点按顶层语义分组渲染`() {
        val graph = DependencyGraphRenderer.mermaid(edges)

        assertTrue(graph.contains("subgraph g_app[\"app\"]"))
        assertTrue(graph.contains("subgraph g_core[\"core\"]"))
        assertTrue(graph.contains("subgraph g_feature_api[\"feature api\"]"))
        assertTrue(graph.contains("subgraph g_feature_impl[\"feature impl\"]"))
        assertTrue(graph.contains("subgraph g_other[\"other\"]"))

        assertTrue(graph.contains("n_app[\":app\"]"))
        assertTrue(graph.contains("n_core_domain[\":core:domain\"]"))
        assertTrue(graph.contains("n_feature_home_api[\":feature:home:api\"]"))
        assertTrue(graph.contains("n_security[\":security\"]"))
    }

    @Test
    fun `每条边恰好出现一次且与输入一致`() {
        val expected = edges.flatMap { (from, targets) ->
            targets.map { to -> DependencyGraphRenderer.nodeId(from) to DependencyGraphRenderer.nodeId(to) }
        }.toSet()

        assertEquals(expected, arrowsIn(DependencyGraphRenderer.mermaid(edges)))
    }

    @Test
    fun `输出与 Map 插入顺序无关`() {
        val reordered = linkedMapOf<String, Set<String>>()
        edges.entries.reversed().forEach { (from, targets) -> reordered[from] = targets.reversed().toSet() }

        assertEquals(DependencyGraphRenderer.mermaid(edges), DependencyGraphRenderer.mermaid(reordered))
    }

    @Test
    fun `markdown 含 region 标记且行尾统一为 LF`() {
        val markdown = DependencyGraphRenderer.markdown(edges)

        assertTrue(markdown.contains("<!--region graph-->"))
        assertTrue(markdown.contains("<!--endregion graph-->"))
        assertTrue(markdown.contains("```mermaid"))
        assertTrue(markdown.endsWith("\n"))
        assertFalse(markdown.contains("\r"))
    }
}

/** 从渲染结果里还原所有箭头（节点 id 对），用于与输入边集合做等值比较。 */
private fun arrowsIn(graph: String): Set<Pair<String, String>> =
    graph.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("n_") && it.contains(" --> ") }
        .map { line ->
            val (fromId, toId) = line.split(" --> ", limit = 2)
            fromId to toId
        }
        .toSet()
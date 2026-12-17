package com.example.fragmject.core.database.model

import com.example.fragmject.core.model.Article
import com.example.fragmject.core.model.History
import com.example.fragmject.core.model.HotKey
import com.example.fragmject.core.model.NavTab
import com.example.fragmject.core.model.ProjectTree
import com.example.fragmject.core.model.Tree
import com.example.fragmject.core.model.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseMappingsTest {

    @Test
    fun `user entity and domain model round trip`() {
        val user = User(
            id = 5,
            username = "alice",
            nickname = "Alice",
            token = "token",
            password = "pwd",
            admin = "true",
            email = "a@b.c",
            icon = "icon",
            type = "1",
            publicName = "pub",
            coinCount = "12",
            collectIds = listOf(1, 2),
        )

        val entity = user.toEntity()
        val restored = entity.toDomain()

        assertEquals(user, restored)
        assertEquals("alice", entity.username)
        assertEquals(5, entity.id)
    }

    @Test
    fun `history mapping round trips`() {
        val history = History(id = 3, key = "bookmark", value = "标题", url = "https://a.com")

        val entity = history.toEntity()

        assertEquals(history, entity.toDomain())
        assertEquals("https://a.com", entity.url)
    }

    @Test
    fun `tree mapping keeps children json and empty children`() {
        val tree = Tree(
            id = "1",
            name = "体系",
            courseId = "c",
            order = "1",
            parentChapterId = "0",
            userControlSetTop = "0",
            visible = "1",
            children = listOf(Tree(id = "2", name = "子节点")),
        )

        val entity = tree.toEntity(cacheKey = "tree", sortOrder = 2)
        assertEquals("1", entity.treeId)
        assertEquals("tree", entity.cacheKey)
        assertEquals(2, entity.sortOrder)
        assertTrue(entity.childrenJson.contains("子节点"))
        val restored = entity.toDomain()
        assertEquals("1", restored.id)
        assertEquals("2", restored.children?.single()?.id)

        val leafEntity = Tree(id = "3", name = "叶子").toEntity("tree", 0)
        assertEquals("", leafEntity.childrenJson)
        assertNull(leafEntity.toDomain().children)
    }

    @Test
    fun `project tree and hot key mapping round trip`() {
        val project = ProjectTree(
            id = "p1",
            name = "项目",
            courseId = "c",
            order = "1",
            parentChapterId = "0",
            userControlSetTop = "0",
            visible = "1",
        )
        val projectEntity = project.toEntity("project_tree", 1)
        assertEquals("p1", projectEntity.projectId)
        assertEquals("project_tree", projectEntity.cacheKey)
        assertEquals(project, projectEntity.toDomain())

        val hotKey = HotKey(id = "h1", name = "热搜", link = "l", order = "1", visible = "1")
        val hotKeyEntity = hotKey.toEntity("hotkey", 0)
        assertEquals("h1", hotKeyEntity.hotKeyId)
        assertEquals(hotKey, hotKeyEntity.toDomain())
    }

    @Test
    fun `nav tab mapping stores articles json and falls back id`() {
        val tab = NavTab(
            cid = "",
            name = "首页",
            articles = listOf(Article(id = "9", title = "文章")),
        )
        val entity = tab.toEntity("nav", 0)

        assertEquals("首页", entity.navId)
        assertTrue(entity.articlesJson.contains("文章"))
        val restored = entity.toDomain()
        assertEquals("9", restored.articles?.single()?.id)
        assertEquals("首页", restored.name)

        val withCid = NavTab(cid = "10", name = "分类").toEntity("nav", 1)
        assertEquals("10", withCid.navId)
        assertEquals("", withCid.articlesJson)
        assertNull(withCid.toDomain().articles)
    }

    @Test
    fun `otp account entity uses content equality`() {
        val first = OtpAccountEntity(
            id = 1,
            issuer = "ACME",
            accountName = "alice",
            secretCipher = byteArrayOf(1, 2, 3),
            algorithm = 0,
            digits = 6,
            period = 30,
            type = 1,
            counter = 5,
            sortOrder = 2,
            createdAt = 100,
        )
        val second = first.copy(secretCipher = byteArrayOf(1, 2, 3))

        assertTrue(first == first)
        assertTrue(first == second)
        assertEquals(first.hashCode(), second.hashCode())
        assertFalse(first.equals("other"))
        assertFalse(first == first.copy(secretCipher = byteArrayOf(9)))
        assertFalse(first == first.copy(issuer = "OTHER"))
        assertEquals(first.hashCode(), first.copy().hashCode())
    }

    @Test
    fun `json converters exclude synthetic delegated fields`() {
        val json = JsonConverters.gson.toJson(WithLazyField())

        assertTrue(json.contains("\"plain\":\"v\""))
        assertFalse(json.contains("delegate"))
    }

    private class WithLazyField {
        @Suppress("unused")
        val plain: String = "v"
        @Suppress("unused")
        val lazyValue: String by lazy { "lazy" }
    }
}

package com.example.fragmject.core.database.local

import android.content.Context
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import com.example.fragmject.core.database.AppDatabase
import com.example.fragmject.core.database.KVDatabase
import com.example.fragmject.core.model.Article
import com.example.fragmject.core.model.HotKey
import com.example.fragmject.core.model.NavTab
import com.example.fragmject.core.model.ProjectTree
import com.example.fragmject.core.model.Tree
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalDatabaseSourcesTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var kv: KVDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        kv = Room.inMemoryDatabaseBuilder(context, KVDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        kv.close()
    }

    @Test
    fun `history data source stores bookmarks browse and search entries`() = runBlocking {
        val repo = HistoryLocalDataSourceImpl(db.historyDao())

        repo.setBookmark("旧标题", "https://a.com")
        repo.setBookmark("新标题", "https://a.com")
        val bookmarks = repo.observeBookmarks().first()
        assertEquals(1, bookmarks.size)
        assertEquals("新标题", bookmarks.single().value)
        assertEquals("新标题", repo.observeBookmark("https://a.com").first()?.value)
        assertNull(repo.observeBookmark("https://missing.com").first())

        assertTrue(repo.observeBrowseHistory().first().isEmpty())
        repo.recordBrowseVisit("第一页", "https://a.com")
        repo.recordBrowseVisit("第二页", "https://b.com")
        val history = repo.observeBrowseHistory().first()
        assertEquals(listOf("第二页", "第一页"), history.map { it.value })

        repo.deleteHistory(history.first())
        assertEquals(1, repo.observeBrowseHistory().first().size)

        repo.recordSearchQuery("kotlin")
        repo.recordSearchQuery("kotlin")
        repo.recordSearchQuery("android")
        val search = repo.observeSearchHistory().first()
        assertEquals(setOf("kotlin", "android"), search.map { it.value }.toSet())
        assertEquals(2, search.size)
    }

    @Test
    fun `hot key project tree system tree and home nav replace all`() = runBlocking {
        val hotKeyRepo = HotKeyLocalDataSourceImpl(db.hotKeyDao())
        hotKeyRepo.saveHotKey(listOf(HotKey(id = "1", name = "a"), HotKey(id = "2", name = "b")))
        assertEquals(listOf("1", "2"), hotKeyRepo.observeHotKey().first().map { it.id })
        hotKeyRepo.saveHotKey(listOf(HotKey(id = "3", name = "c")))
        assertEquals(listOf("3"), hotKeyRepo.observeHotKey().first().map { it.id })

        val projectRepo = ProjectTreeLocalDataSourceImpl(db.projectTreeDao())
        projectRepo.saveProjectTree(
            listOf(
                ProjectTree(id = "p1", name = "n1"),
                ProjectTree(id = "p2", name = "n2"),
            ),
        )
        assertEquals(listOf("p1", "p2"), projectRepo.observeProjectTree().first().map { it.id })
        projectRepo.saveProjectTree(listOf(ProjectTree(id = "p3", name = "n3")))
        assertEquals(listOf("p3"), projectRepo.observeProjectTree().first().map { it.id })

        val systemRepo = SystemTreeLocalDataSourceImpl(db.treeDao())
        systemRepo.saveSystemTree(listOf(Tree(id = "t1", name = "n1", children = listOf(Tree(id = "t2")))))
        val trees = systemRepo.observeSystemTree().first()
        assertEquals("t1", trees.single().id)
        assertEquals("t2", trees.single().children?.single()?.id)
        systemRepo.saveSystemTree(listOf(Tree(id = "t3", name = "n3")))
        assertEquals(listOf("t3"), systemRepo.observeSystemTree().first().map { it.id })

        val homeNavRepo = HomeNavLocalDataSourceImpl(db.homeNavDao())
        homeNavRepo.saveNavigation(
            listOf(
                NavTab(cid = "1", name = "A", articles = listOf(Article(id = "9"))),
                NavTab(cid = "2", name = "B"),
            ),
        )
        val tabs = homeNavRepo.observeNavigation().first()
        assertEquals(listOf("1", "2"), tabs.map { it.cid })
        assertEquals("9", tabs.first().articles?.single()?.id)
        assertNull(tabs[1].articles)
        homeNavRepo.saveNavigation(listOf(NavTab(cid = "3", name = "C")))
        assertEquals(listOf("3"), homeNavRepo.observeNavigation().first().map { it.cid })
    }

    @Test
    fun `key value theme and schedule adapters use kv database`() = runBlocking {
        val keyValue = KeyValueLocalDataSourceImpl(kv)
        assertEquals("", keyValue.observeValue("missing").first())
        assertTrue(keyValue.setValue("k", "v"))
        assertEquals("v", keyValue.observeValue("k").first())
        assertTrue(keyValue.setValue("k", "v2"))
        assertEquals("v2", kv.getValue("k"))
        assertEquals("", kv.getValue("missing"))

        val theme = ThemeLocalDataSourceImpl(kv)
        assertFalse(theme.observeDarkTheme().first())
        theme.setDarkTheme(true)
        assertTrue(theme.observeDarkTheme().first())
        theme.setDarkTheme(false)
        assertFalse(theme.observeDarkTheme().first())

        val schedule = ScheduleLocalDataSourceImpl(kv)
        assertTrue(schedule.getSchedule(2024, 1, 2).isEmpty())
        schedule.setSchedule(2024, 1, 2, listOf("站会", "评审"))
        assertEquals(listOf("站会", "评审"), schedule.getSchedule(2024, 1, 2))
        schedule.setSchedule(2024, 1, 2, emptyList())
        assertTrue(schedule.getSchedule(2024, 1, 2).isEmpty())

        kv.setValue("schedule_2024_2_3", "{not-json")
        assertTrue(schedule.getSchedule(2024, 2, 3).isEmpty())
    }

    @Test
    fun `kv database build registers cleanup callback`() = runBlocking {
        val name = "kv_database"
        context.deleteDatabase(name)
        try {
            val first = KVDatabase.build(context)
            try {
                first.setValue("a", "1")
                first.setValue("picture_edit_replacement:1", "x")
                assertEquals("1", first.getValue("a"))
            } finally {
                first.close()
            }
            val reopened = KVDatabase.build(context)
            try {
                assertEquals("1", reopened.getValue("a"))
                assertEquals("", reopened.getValue("picture_edit_replacement:1"))
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}

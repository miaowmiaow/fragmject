package com.example.fragmject.core.database

import androidx.room3.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.fragmject.core.database.model.HistoryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 历史限额必须按 `key` 隔离：书签与浏览历史共用一张表，全局裁剪会把书签当「最旧记录」删掉。
 *
 * 这是「用户数据丢失」级回归，不能只靠 SQL 编译通过来保证。
 */
@RunWith(AndroidJUnit4::class)
class HistoryDaoTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun trimKeyToLimit_only_removes_rows_of_the_target_key() = runBlocking {
        val dao = db.historyDao()
        dao.insert(HistoryEntity(id = 0, key = "bookmark", value = "旧书签", url = "u-bookmark"))
        repeat(3) { index ->
            dao.insert(HistoryEntity(id = 0, key = "browse_history", value = "h$index", url = "u$index"))
        }

        dao.trimKeyToLimit(key = "browse_history", limit = 2)

        // 浏览历史按 id 倒序保留最新两条
        assertEquals(
            listOf("u2", "u1"),
            dao.getByKey("browse_history").first().map { it.url },
        )
        // 书签不受浏览历史裁剪影响
        assertEquals(1, dao.getByKey("bookmark").first().size)
    }

    @Test
    fun getByKeyLimited_returns_newest_rows_only() = runBlocking {
        val dao = db.historyDao()
        repeat(5) { index ->
            dao.insert(
                HistoryEntity(id = 0, key = "browse_history", value = "h$index", url = "u$index"),
            )
        }

        assertEquals(
            listOf("u4", "u3"),
            dao.getByKeyLimited("browse_history", limit = 2).first().map { it.url },
        )
    }

    @Test
    fun getByKeyLimited_capsHistoryAtTwoHundredRows() = runBlocking {
        val dao = db.historyDao()
        repeat(250) { index ->
            dao.insert(
                HistoryEntity(id = 0, key = "browse_history", value = "h$index", url = "u$index"),
            )
        }

        val newest = dao.getByKeyLimited("browse_history", limit = 200).first()

        assertEquals(200, newest.size)
        assertEquals("u249", newest.first().url)
        assertEquals("u50", newest.last().url)
    }

    @Test
    fun observeByUrl_returns_only_the_matching_bookmark() = runBlocking {
        val dao = db.historyDao()
        dao.insert(HistoryEntity(id = 0, key = "bookmark", value = "书签", url = "u1"))

        assertEquals("书签", dao.observeByUrl("bookmark", "u1").first()?.value)
        assertNull(dao.observeByUrl("bookmark", "missing").first())
    }
}

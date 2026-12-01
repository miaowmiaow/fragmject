package com.example.fragmject.core.database

import androidx.room3.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.fragmject.core.database.model.HistoryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
    fun `trimKeyToLimit only removes rows of the target key`() = runBlocking {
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
}

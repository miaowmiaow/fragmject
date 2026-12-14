package com.example.fragmject.core.database

import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import com.example.fragmject.core.database.model.HistoryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 历史展示上限的 JVM 回归：250 条浏览记录只能取出最新 200 条。
 *
 * 用 Robolectric + Room in-memory，避免依赖设备安装测试 APK。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HistoryDaoLimitTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `history display is capped at two hundred newest rows`() = runBlocking {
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
}

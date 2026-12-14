package com.example.fragmject.core.database.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import com.example.fragmject.core.database.model.HistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {

    companion object {
        private const val TRIM_CHECK_INTERVAL = 50L
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(history: HistoryEntity): Long

    @Query("SELECT * FROM History WHERE `key` = :key ORDER BY id DESC")
    fun getByKey(key: String): Flow<List<HistoryEntity>>

    /**
     * 与 [getByKey] 相同，但限制返回条数。
     *
     * 浏览/搜索历史用它做展示上限：Room 的失效是表级，每次新增都会重跑查询；
     * 不加 LIMIT 时用户历史越多，每次写入的实例化与映射成本越高。
     */
    @Query("SELECT * FROM History WHERE `key` = :key ORDER BY id DESC LIMIT :limit")
    fun getByKeyLimited(key: String, limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM History WHERE `key` = :key And `value` = :value ORDER BY id DESC LIMIT 1")
    suspend fun getByValue(key: String, value: String): HistoryEntity?

    @Query("SELECT * FROM History WHERE `key` = :key And `url` = :url ORDER BY id DESC LIMIT 1")
    suspend fun getByUrl(key: String, url: String): HistoryEntity?

    /**
     * 观察某个 URL 是否已收藏。
     *
     * 文章页只需要一行，不能取全部书签再 `firstOrNull`：书签表每写入一次都会
     * 让所有同表 Flow 重查，文章页每打开一篇就会扫一遍全部书签。
     */
    @Query("SELECT * FROM History WHERE `key` = :key And `url` = :url ORDER BY id DESC LIMIT 1")
    fun observeByUrl(key: String, url: String): Flow<HistoryEntity?>

    /**
     * 只裁剪指定 key 的旧记录。
     *
     * 不能再用全局 `id NOT IN (...)`：书签与浏览历史共用一张表时，全局裁剪会把
     * 用户长期保存的书签当成「最旧记录」删掉。
     */
    @Query(
        """
        DELETE FROM History
        WHERE `key` = :key
          AND id NOT IN (SELECT id FROM History WHERE `key` = :key ORDER BY id DESC LIMIT :limit)
        """,
    )
    suspend fun trimKeyToLimit(key: String, limit: Int): Int

    @Delete
    suspend fun delete(history: HistoryEntity): Int

    /**
     * 插入并按 key 的限额裁剪。
     *
     * [limit] 为 null 表示该 key 不限额（书签）：书签是用户主动保存的长期数据，
     * 不能因为浏览历史增长而被挤掉。每 [TRIM_CHECK_INTERVAL] 次插入才裁剪一次，
     * 避免每次写入都跑 DELETE 子查询。
     */
    @Transaction
    suspend fun insertWithLimitCheck(history: HistoryEntity, limit: Int?) {
        val insertedId = insert(history)
        if (limit != null && insertedId % TRIM_CHECK_INTERVAL == 0L) {
            trimKeyToLimit(history.key, limit)
        }
    }

    /**
     * 覆盖写入书签：删除同 url 的旧记录后插入新记录。
     *
     * 必须整体置于 @Transaction：拆成三步调用时，并发写入同一 key 会互相踩踏，
     * 产生重复行或丢失记录。
     */
    @Transaction
    suspend fun replaceByUrl(key: String, value: String, url: String, limit: Int?) {
        getByUrl(key = key, url = url)?.let { delete(it) }
        insertWithLimitCheck(HistoryEntity(id = 0, key = key, value = value, url = url), limit)
    }

    /** 覆盖写入搜索词：删除同 value 的旧记录后插入新记录。 */
    @Transaction
    suspend fun replaceByValue(key: String, value: String, limit: Int?) {
        getByValue(key = key, value = value)?.let { delete(it) }
        insertWithLimitCheck(HistoryEntity(id = 0, key = key, value = value), limit)
    }
}
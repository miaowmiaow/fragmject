package com.example.fragmject.core.database.local

import com.example.fragmject.core.database.dao.HistoryDao
import com.example.fragmject.core.database.model.toDomain
import com.example.fragmject.core.database.model.toEntity
import com.example.fragmject.core.domain.repository.HistoryRepository
import com.example.fragmject.core.model.History
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [HistoryRepository] 的 Room 适配器实现。
 *
 * 按 key 划分书签 / 浏览历史 / 搜索记录，对外只暴露领域模型 [History]，
 * Room Entity 不泄漏到 data 层。
 */
@Singleton
class HistoryLocalDataSourceImpl @Inject constructor(
    private val historyDao: HistoryDao,
) : HistoryRepository {

    private companion object {
        const val KEY_BOOKMARK = "bookmark"
        const val KEY_BROWSE_HISTORY = "browse_history"
        const val KEY_SEARCH_HISTORY = "search_history"

        // 书签不限额（limit = null）：它是用户主动保存的长期数据，
        // 不能因为浏览历史增长被当成「最旧记录」挤掉。
        const val BROWSE_HISTORY_LIMIT = 10000
        const val SEARCH_HISTORY_LIMIT = 10000

        // 展示上限与存储上限分离：底表仍保留 10000 条供后续扩展/去重，
        // 但历史页与搜索页只观察最近 200 条，避免每次写入都映射整表。
        const val HISTORY_DISPLAY_LIMIT = 200
    }

    override fun observeBookmarks(): Flow<List<History>> =
        historyDao.getByKey(KEY_BOOKMARK).map { list -> list.map { it.toDomain() } }

    override fun observeBrowseHistory(): Flow<List<History>> =
        historyDao.getByKeyLimited(KEY_BROWSE_HISTORY, HISTORY_DISPLAY_LIMIT)
            .map { list -> list.map { it.toDomain() } }

    override fun observeSearchHistory(): Flow<List<History>> =
        historyDao.getByKeyLimited(KEY_SEARCH_HISTORY, HISTORY_DISPLAY_LIMIT)
            .map { list -> list.map { it.toDomain() } }

    override fun observeBookmark(url: String): Flow<History?> =
        historyDao.observeByUrl(KEY_BOOKMARK, url).map { it?.toDomain() }

    // 「查询 → 删除旧记录 → 插入」的原子性由 DAO 的 @Transaction 方法保证：
    // @Transaction 只在 Room 生成的 DAO 实现中生效，标注在本类方法上无效。
    override suspend fun setBookmark(value: String, url: String) {
        historyDao.replaceByUrl(key = KEY_BOOKMARK, value = value, url = url, limit = null)
    }

    override suspend fun recordBrowseVisit(value: String, url: String) {
        historyDao.replaceByUrl(
            key = KEY_BROWSE_HISTORY,
            value = value,
            url = url,
            limit = BROWSE_HISTORY_LIMIT,
        )
    }

    override suspend fun recordSearchQuery(value: String) {
        historyDao.replaceByValue(
            key = KEY_SEARCH_HISTORY,
            value = value,
            limit = SEARCH_HISTORY_LIMIT,
        )
    }

    override suspend fun deleteHistory(history: History) {
        historyDao.delete(history.toEntity())
    }
}

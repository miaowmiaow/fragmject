package com.example.fragmject.core.testing

import com.example.fragmject.core.domain.repository.HistoryRepository
import com.example.fragmject.core.model.History
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** 浏览历史/书签/搜索历史的共享替身，覆盖三处 feature 测试的读写与记录断言。 */
class FakeHistoryRepository(
    private val bookmarks: Flow<List<History>> = flowOf(emptyList()),
    private val history: Flow<List<History>> = flowOf(emptyList()),
    searchHistory: List<History> = emptyList(),
) : HistoryRepository {
    private val searchFlow = MutableStateFlow(searchHistory)
    val recorded = mutableListOf<Pair<String, String>>()
    val visits = mutableListOf<Pair<String, String>>()
    val setBookmarks = mutableListOf<Pair<String, String>>()
    val recordedQueries = mutableListOf<String>()
    val deleted = mutableListOf<History>()
    val deletedHistories = mutableListOf<History>()

    override fun observeBookmarks(): Flow<List<History>> = bookmarks

    override fun observeBrowseHistory(): Flow<List<History>> = history

    override fun observeSearchHistory(): Flow<List<History>> = searchFlow

    override fun observeBookmark(url: String): Flow<History?> =
        bookmarks.map { list -> list.firstOrNull { it.url == url } }

    override suspend fun setBookmark(value: String, url: String) {
        setBookmarks += value to url
    }

    override suspend fun recordBrowseVisit(value: String, url: String) {
        recorded += value to url
        visits += value to url
    }

    override suspend fun recordSearchQuery(value: String) {
        recordedQueries += value
    }

    override suspend fun deleteHistory(history: History) {
        deleted += history
        deletedHistories += history
    }
}

package com.example.fragmject.feature.home.ui.common

import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow

/**
 * 有界的分页流缓存。
 *
 * `cachedIn(scope)` 会启动一个与 scope 同生命周期的缓存协程；只把 Flow 从 Map 里删掉
 * 并不会停止它，分类越多占用越大。因此每个条目使用独立子 scope，LRU 淘汰时取消该
 * scope，连同 cachedIn 的缓存一起释放。
 */
internal class PagerFlowCache<T : Any>(
    private val maxEntries: Int,
    private val scope: CoroutineScope,
) {

    private class Entry<T : Any>(
        val flow: Flow<PagingData<T>>,
        val scope: CoroutineScope,
    )

    /** accessOrder=true：get 会更新访问顺序，队首即最久未用。 */
    private val entries = object : LinkedHashMap<String, Entry<T>>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry<T>>): Boolean {
            if (size <= maxEntries) return false
            eldest.value.scope.cancel()
            return true
        }
    }

    private val lock = Any()

    fun get(key: String, factory: () -> Flow<PagingData<T>>): Flow<PagingData<T>> =
        synchronized(lock) {
            entries[key]?.flow ?: run {
                val child = CoroutineScope(
                    scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]),
                )
                val flow = factory().cachedIn(child)
                entries[key] = Entry(flow, child)
                flow
            }
        }

    /** ViewModel 清理时调用：取消所有 cachedIn 子 scope。 */
    fun clear() = synchronized(lock) {
        entries.values.forEach { it.scope.cancel() }
        entries.clear()
    }
}

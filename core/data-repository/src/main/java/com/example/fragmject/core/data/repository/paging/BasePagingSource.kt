package com.example.fragmject.core.data.repository.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.example.fragmject.core.data.contract.model.DataResponse
import com.example.fragmject.core.data.contract.model.isSuccess
import kotlinx.coroutines.CancellationException

internal class PagingResponseException(
    message: String,
    val errorCode: String? = null,
) : IllegalStateException(message)

internal fun <T : Any> DataResponse<T>.requirePagingData(): T {
    if (!isSuccess) {
        val message = errorMsg.ifBlank { "分页请求失败" }
        throw PagingResponseException(
            message = "$message（错误码：${errorCode.ifBlank { "缺失" }}）",
            errorCode = errorCode,
        )
    }
    return data.requirePagingField("data")
}

internal fun <T : Any> T?.requirePagingField(fieldName: String): T =
    this ?: throw PagingResponseException("分页响应缺少必需字段：$fieldName")

/**
 * 分页数据统一视图：屏蔽不同接口返回结构中 [items]/[over] 的具体差异。
 *
 * @param items 当前页数据列表
 * @param over 服务端是否已到末页
 */
data class PageData<T : Any>(
    val items: List<T>,
    val over: Boolean,
)

/**
 * 纯网络分页源工厂：以起始页 + 单页加载 lambda 构造 [BasePagingSource]，
 * 各接口不再声明独立子类。
 */
internal fun <T : Any> pagingSource(
    startPage: Int,
    loadPage: suspend (page: Int) -> PageData<T>,
): BasePagingSource<T> = object : BasePagingSource<T>(startPage) {
    override suspend fun fetchPage(page: Int): PageData<T> = loadPage(page)
}

/** 解包分页列表字段；字段缺失时抛出与 [requirePagingData] 一致的异常。 */
internal fun <T : Any> pageData(
    items: List<T>?,
    over: Boolean,
    fieldName: String = "data.datas",
): PageData<T> = PageData(items = items.requirePagingField(fieldName), over = over)

/**
 * 基于 page 的 [PagingSource] 基类，收敛所有「纯网络分页源」的重复逻辑：
 * - 起始页、prev/next key 计算、空列表兜底；
 * - [CancellationException] 原样向上抛出，避免吞掉协程取消信号。
 *
 * 子类只需提供 [startPage] 与 [fetchPage]（一次页请求 + data 解包），
 * 不再各自实现 load / getRefreshKey。
 */
abstract class BasePagingSource<T : Any>(
    private val startPage: Int,
) : PagingSource<Int, T>() {

    /** 加载第 [page] 页并返回统一分页视图。 */
    protected abstract suspend fun fetchPage(page: Int): PageData<T>

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
        val page = params.key ?: startPage
        return try {
            val result = fetchPage(page)
            val over = result.over || result.items.isEmpty()
            LoadResult.Page(
                data = result.items,
                prevKey = if (page > startPage) page - 1 else null,
                nextKey = if (over) null else page + 1,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, T>): Int? {
        val anchor = state.anchorPosition ?: return null
        val page = state.closestPageToPosition(anchor) ?: return null
        return page.prevKey?.plus(1) ?: page.nextKey?.minus(1)
    }
}

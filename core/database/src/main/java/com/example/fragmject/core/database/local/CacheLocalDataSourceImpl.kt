package com.example.fragmject.core.database.local

import com.example.fragmject.core.data.contract.local.HomeNavLocalDataSource
import com.example.fragmject.core.data.contract.local.HotKeyLocalDataSource
import com.example.fragmject.core.data.contract.local.ProjectTreeLocalDataSource
import com.example.fragmject.core.data.contract.local.SystemTreeLocalDataSource
import com.example.fragmject.core.database.dao.HomeNavDao
import com.example.fragmject.core.database.dao.HotKeyDao
import com.example.fragmject.core.database.dao.ProjectTreeDao
import com.example.fragmject.core.database.dao.TreeDao
import com.example.fragmject.core.database.model.toDomain
import com.example.fragmject.core.database.model.toEntity
import com.example.fragmject.core.model.HotKey
import com.example.fragmject.core.model.NavTab
import com.example.fragmject.core.model.ProjectTree
import com.example.fragmject.core.model.Tree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 4 张单页缓存表的 Room 适配器（体系树 / 首页导航 / 项目树 / 热词）。
 *
 * 均采用「单页缓存 + 整表替换」策略，对外只暴露领域模型；原先 4 个同构实现合并于此。
 */
@Singleton
class CacheLocalDataSourceImpl @Inject constructor(
    private val treeDao: TreeDao,
    private val homeNavDao: HomeNavDao,
    private val projectTreeDao: ProjectTreeDao,
    private val hotKeyDao: HotKeyDao,
) : SystemTreeLocalDataSource, HomeNavLocalDataSource, ProjectTreeLocalDataSource, HotKeyLocalDataSource {

    private companion object {
        const val KEY_TREE = "tree"
        const val KEY_NAV = "nav"
        const val KEY_PROJECT_TREE = "project_tree"
        const val KEY_HOTKEY = "hotkey"
    }

    override fun observeSystemTree(): Flow<List<Tree>> =
        treeDao.getByCacheKey(KEY_TREE)
            .map { entities -> entities.map { it.toDomain() } }
            // toDomain 内含 Gson 反序列化（childrenJson），放后台线程，避免阻塞主线程
            .flowOn(Dispatchers.Default)

    override suspend fun saveSystemTree(items: List<Tree>) {
        treeDao.replaceAll(KEY_TREE, items.mapIndexed { i, tree -> tree.toEntity(KEY_TREE, i) })
    }

    override fun observeNavigation(): Flow<List<NavTab>> =
        homeNavDao.getByCacheKey(KEY_NAV)
            .map { entities -> entities.map { it.toDomain() } }
            // toDomain 内含 Gson 反序列化（articlesJson），放后台线程：
            // 否则 Room Flow 每次发射都在 viewModelScope 主线程反序列化，阻塞主线程导致掉帧
            .flowOn(Dispatchers.Default)

    override suspend fun saveNavigation(items: List<NavTab>) {
        homeNavDao.replaceAll(KEY_NAV, items.mapIndexed { i, nav -> nav.toEntity(KEY_NAV, i) })
    }

    override fun observeProjectTree(): Flow<List<ProjectTree>> =
        projectTreeDao.getByCacheKey(KEY_PROJECT_TREE)
            .map { entities -> entities.map { it.toDomain() } }

    override suspend fun saveProjectTree(items: List<ProjectTree>) {
        projectTreeDao.replaceAll(
            KEY_PROJECT_TREE,
            items.mapIndexed { i, pt -> pt.toEntity(KEY_PROJECT_TREE, i) },
        )
    }

    override fun observeHotKey(): Flow<List<HotKey>> =
        hotKeyDao.getByCacheKey(KEY_HOTKEY)
            .map { entities -> entities.map { it.toDomain() } }

    override suspend fun saveHotKey(items: List<HotKey>) {
        hotKeyDao.replaceAll(KEY_HOTKEY, items.mapIndexed { i, hk -> hk.toEntity(KEY_HOTKEY, i) })
    }
}

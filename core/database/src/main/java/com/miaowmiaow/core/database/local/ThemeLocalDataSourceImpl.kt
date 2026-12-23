package com.miaowmiaow.core.database.local

import com.miaowmiaow.core.database.KVDatabase
import com.miaowmiaow.core.domain.repository.ThemeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ThemeRepository] 的 KV 适配器实现。
 */
@Singleton
class ThemeLocalDataSourceImpl @Inject constructor(
    private val kvDatabase: KVDatabase,
) : ThemeRepository {

    private companion object {
        const val KEY_DARK_THEME = "dark_theme"
    }

    override fun observeDarkTheme(): Flow<Boolean> =
        kvDatabase.observeValue(KEY_DARK_THEME).map { it.toBoolean() }

    override suspend fun setDarkTheme(dark: Boolean): Boolean =
        kvDatabase.setValue(KEY_DARK_THEME, dark.toString())
}

package com.example.fragmject.core.database.dao

import androidx.room3.Dao
import androidx.room3.Query
import com.example.fragmject.core.database.model.HotKeyEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HotKeyDao : CacheWriteDao<HotKeyEntity> {

    @Query("SELECT * FROM hot_key WHERE cache_key = :cacheKey ORDER BY sort_order ASC")
    fun getByCacheKey(cacheKey: String): Flow<List<HotKeyEntity>>

    @Query("DELETE FROM hot_key WHERE cache_key = :cacheKey")
    override suspend fun deleteByCacheKey(cacheKey: String)
}

package com.example.fragmject.core.database.dao

import androidx.room3.Dao
import androidx.room3.Query
import com.example.fragmject.core.database.model.HomeNavEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HomeNavDao : CacheWriteDao<HomeNavEntity> {

    @Query("SELECT * FROM home_nav WHERE cache_key = :cacheKey ORDER BY sort_order ASC")
    fun getByCacheKey(cacheKey: String): Flow<List<HomeNavEntity>>

    @Query("DELETE FROM home_nav WHERE cache_key = :cacheKey")
    override suspend fun deleteByCacheKey(cacheKey: String)
}

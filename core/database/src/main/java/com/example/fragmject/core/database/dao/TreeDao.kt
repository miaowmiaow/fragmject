package com.example.fragmject.core.database.dao

import androidx.room3.Dao
import androidx.room3.Query
import com.example.fragmject.core.database.model.TreeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TreeDao : CacheWriteDao<TreeEntity> {

    @Query("SELECT * FROM tree WHERE cache_key = :cacheKey ORDER BY sort_order ASC")
    fun getByCacheKey(cacheKey: String): Flow<List<TreeEntity>>

    @Query("DELETE FROM tree WHERE cache_key = :cacheKey")
    override suspend fun deleteByCacheKey(cacheKey: String)
}

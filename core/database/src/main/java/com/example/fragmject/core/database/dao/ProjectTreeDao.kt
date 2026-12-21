package com.example.fragmject.core.database.dao

import androidx.room3.Dao
import androidx.room3.Query
import com.example.fragmject.core.database.model.ProjectTreeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectTreeDao : CacheWriteDao<ProjectTreeEntity> {

    @Query("SELECT * FROM project_tree WHERE cache_key = :cacheKey ORDER BY sort_order ASC")
    fun getByCacheKey(cacheKey: String): Flow<List<ProjectTreeEntity>>

    @Query("DELETE FROM project_tree WHERE cache_key = :cacheKey")
    override suspend fun deleteByCacheKey(cacheKey: String)
}

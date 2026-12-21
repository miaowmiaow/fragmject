package com.example.fragmject.core.database.dao

import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Transaction

/**
 * 缓存表 DAO 的公共写入契约：整表替换（先按 cacheKey 删除，再批量插入）。
 *
 * 4 个缓存表（system tree / home nav / project tree / hot key）原本各自复制了一份
 * `insertAll + @Transaction replaceAll`，收敛在这里避免结构漂移。
 */
interface CacheWriteDao<E> {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<E>)

    @Transaction
    suspend fun replaceAll(cacheKey: String, entities: List<E>) {
        deleteByCacheKey(cacheKey)
        insertAll(entities)
    }

    suspend fun deleteByCacheKey(cacheKey: String)
}

package com.miaowmiaow.core.domain.repository

import com.miaowmiaow.core.domain.otp.OtpAccount
import kotlinx.coroutines.flow.Flow

/**
 * Authenticator 账户领域端口。
 *
 * 加解密由实现负责：领域层拿到的 [OtpAccount.secret] 是 Base32 明文，
 * 但持久化形态必须是密文，明文密钥不得落库。
 */
interface OtpAccountRepository {

    /** 按 sort_order 升序观察全部账户。 */
    fun observeAll(): Flow<List<OtpAccount>>

    suspend fun getById(id: Long): OtpAccount?

    /** 新增账户并返回新 id；sort_order 由实现统一追加到末尾，调用方无需关心。 */
    suspend fun add(account: OtpAccount): Long

    /**
     * 批量新增（单事务）：要么全部写入，要么全部回滚，不会留下部分导入结果。
     *
     * 用于二维码批量导入这类「要么都进、要么都别进」的场景；失败时抛异常。
     * 返回新 id 列表，顺序与 [accounts] 一致。
     */
    suspend fun addAll(accounts: List<OtpAccount>): List<Long>

    suspend fun update(account: OtpAccount)

    suspend fun delete(id: Long)

    /** 交换两条账户的 sort_order（单事务，只更新排序字段，不触碰 counter）。 */
    suspend fun swapSortOrder(firstId: Long, firstOrder: Int, secondId: Long, secondOrder: Int)

    /**
     * 条件推进 HOTP counter：仅当库中 counter 等于 [expected] 时 +1。
     * 返回 true 表示已推进；false 表示并发推进或该行已不存在。
     */
    suspend fun advanceHotpCounter(id: Long, expected: Long): Boolean
}

package com.miaowmiaow.core.database.local

import com.miaowmiaow.core.android.platform.crypto.KeystoreSecretCipher
import com.miaowmiaow.core.database.dao.OtpAccountDao
import com.miaowmiaow.core.database.model.OtpAccountEntity
import com.miaowmiaow.core.domain.otp.OtpAccount
import com.miaowmiaow.core.domain.otp.OtpAlgorithm
import com.miaowmiaow.core.domain.otp.OtpType
import com.miaowmiaow.core.domain.repository.OtpAccountRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Authenticator 账户实现：database **直接实现 domain 端口**（与 History/Theme 一致的
 * 零透传层做法），不再经过 data-repository 中转。
 *
 * 明文密钥只存在于内存：入库前用 Keystore 加密，出库后解密，
 * Room Entity 与数据库文件中都不出现明文。
 */
@Singleton
class OtpAccountRepositoryImpl @Inject constructor(
    private val otpAccountDao: OtpAccountDao,
) : OtpAccountRepository {

    override fun observeAll(): Flow<List<OtpAccount>> =
        otpAccountDao.observeAll()
            .map { entities -> entities.map { it.toDomainOrUnreadable() } }
            .flowOn(Dispatchers.IO)

    override suspend fun getById(id: Long): OtpAccount? = withContext(Dispatchers.IO) {
        otpAccountDao.getById(id)?.toDomainOrUnreadable()
    }

    override suspend fun add(account: OtpAccount): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        otpAccountDao.insertAllAppendingSort(listOf(account.toEntity(sortOrder = 0, createdAt = now)))
            .single()
    }

    override suspend fun addAll(accounts: List<OtpAccount>): List<Long> =
        withContext(Dispatchers.IO) {
            if (accounts.isEmpty()) return@withContext emptyList()
            val now = System.currentTimeMillis()
            // 加密在事务外完成：任何一条加密失败都不会先写入其它账户，
            // 真正的多条 insert 由 DAO 的单事务方法保证原子性
            val entities = accounts.map { it.toEntity(sortOrder = 0, createdAt = now) }
            otpAccountDao.insertAllAppendingSort(entities)
        }

    override suspend fun update(account: OtpAccount) = withContext(Dispatchers.IO) {
        // created_at 不属于领域模型，沿用库中原有值
        val existing = otpAccountDao.getById(account.id) ?: return@withContext
        otpAccountDao.update(
            account.toEntity(sortOrder = account.sortOrder, createdAt = existing.createdAt)
                .copy(id = account.id),
        )
    }

    override suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        otpAccountDao.deleteById(id)
    }

    override suspend fun swapSortOrder(
        firstId: Long,
        firstOrder: Int,
        secondId: Long,
        secondOrder: Int,
    ) = withContext(Dispatchers.IO) {
        otpAccountDao.swapSortOrder(firstId, firstOrder, secondId, secondOrder)
    }

    override suspend fun advanceHotpCounter(id: Long, expected: Long): Boolean =
        withContext(Dispatchers.IO) {
            otpAccountDao.incrementCounter(id, expected) > 0
        }

    /**
     * 领域模型 → Entity（仅新增路径）。
     *
     * [sortOrder] 传 0 作占位，实际序号由 `OtpAccountDao.insertAllAppendingSort` 在事务内续接。
     */
    private fun OtpAccount.toEntity(sortOrder: Int, createdAt: Long): OtpAccountEntity =
        OtpAccountEntity(
            issuer = issuer,
            accountName = accountName,
            secretCipher = KeystoreSecretCipher.encrypt(secret),
            algorithm = algorithm.ordinal,
            digits = digits,
            period = period,
            type = type.ordinal,
            counter = counter,
            sortOrder = sortOrder,
            createdAt = createdAt,
        )

    /** 逐行解密：单行密文损坏或密钥失效时降级为「不可读」，不拖垮整个列表。 */
    private fun OtpAccountEntity.toDomainOrUnreadable(): OtpAccount {
        val secret = try {
            KeystoreSecretCipher.decrypt(secretCipher)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return OtpAccount(
                id = id,
                issuer = issuer,
                accountName = accountName,
                secret = "",
                algorithm = OtpAlgorithm.fromOrdinal(algorithm),
                digits = digits,
                period = period,
                type = OtpType.fromOrdinal(type),
                counter = counter,
                sortOrder = sortOrder,
                unreadable = true,
            )
        }
        return OtpAccount(
            id = id,
            issuer = issuer,
            accountName = accountName,
            secret = secret,
            algorithm = OtpAlgorithm.fromOrdinal(algorithm),
            digits = digits,
            period = period,
            type = OtpType.fromOrdinal(type),
            counter = counter,
            sortOrder = sortOrder,
        )
    }
}

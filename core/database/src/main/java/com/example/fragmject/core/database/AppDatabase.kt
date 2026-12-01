package com.example.fragmject.core.database

import android.content.Context
import android.util.Log
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import com.example.fragmject.core.database.crypto.UserFieldCipher
import com.example.fragmject.core.database.dao.HistoryDao
import com.example.fragmject.core.database.dao.HomeNavDao
import com.example.fragmject.core.database.dao.HotKeyDao
import com.example.fragmject.core.database.dao.OtpAccountDao
import com.example.fragmject.core.database.dao.ProjectTreeDao
import com.example.fragmject.core.database.dao.TreeDao
import com.example.fragmject.core.database.dao.UserDao
import com.example.fragmject.core.database.model.HistoryEntity
import com.example.fragmject.core.database.model.HotKeyEntity
import com.example.fragmject.core.database.model.HomeNavEntity
import com.example.fragmject.core.database.model.OtpAccountEntity
import com.example.fragmject.core.database.model.ProjectTreeEntity
import com.example.fragmject.core.database.model.TreeEntity
import com.example.fragmject.core.database.model.UserEntity

@Database(
    entities = [
        HistoryEntity::class,
        UserEntity::class,
        TreeEntity::class,
        HomeNavEntity::class,
        HotKeyEntity::class,
        ProjectTreeEntity::class,
        OtpAccountEntity::class,
    ],
    version = 16,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun historyDao(): HistoryDao
    abstract fun userDao(): UserDao
    abstract fun treeDao(): TreeDao
    abstract fun homeNavDao(): HomeNavDao
    abstract fun hotKeyDao(): HotKeyDao
    abstract fun projectTreeDao(): ProjectTreeDao
    abstract fun otpAccountDao(): OtpAccountDao

    companion object {

        private const val TAG = "AppDatabase"

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override suspend fun migrate(connection: SQLiteConnection) {
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_History_key_id` ON `History` (`key`, `id`)"
                )
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_History_key_value_id` ON `History` (`key`, `value`, `id`)"
                )
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_History_key_url_id` ON `History` (`key`, `url`, `id`)"
                )
            }
        }

        /**
         * v5 → v6：删除 `User.dark_theme`。
         *
         * 不能用 `ALTER TABLE ... DROP COLUMN`：该语法要求 SQLite 3.35+，而 API 34 才普遍具备，
         * 项目 minSdk 是 26；在 API 26–33 上迁移会抛异常，`build()` 没有 destructive fallback，
         * 结果是数据库打不开、应用无法启动。改为各版本一致的「建新表 → 复制 → 删旧表 → 改名」。
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override suspend fun migrate(connection: SQLiteConnection) {
                executeSql(
                    connection,
                    """
                    CREATE TABLE IF NOT EXISTS `User_new` (
                        `id` INTEGER NOT NULL,
                        `username` TEXT,
                        `nickname` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                executeSql(
                    connection,
                    "INSERT INTO `User_new` (`id`, `username`, `nickname`) " +
                        "SELECT `id`, `username`, `nickname` FROM `User`",
                )
                executeSql(connection, "DROP TABLE `User`")
                executeSql(connection, "ALTER TABLE `User_new` RENAME TO `User`")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override suspend fun migrate(connection: SQLiteConnection) {
                executeSql(connection, "ALTER TABLE `User` ADD COLUMN `icon` TEXT")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override suspend fun migrate(connection: SQLiteConnection) {
                executeSql(
                    connection, """
                    CREATE TABLE IF NOT EXISTS `article` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `articleId` TEXT NOT NULL,
                        `cache_key` TEXT NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `author` TEXT NOT NULL DEFAULT '',
                        `link` TEXT NOT NULL DEFAULT '',
                        `chapter_name` TEXT NOT NULL DEFAULT '',
                        `super_chapter_name` TEXT NOT NULL DEFAULT '',
                        `nice_date` TEXT NOT NULL DEFAULT '',
                        `envelope_pic` TEXT NOT NULL DEFAULT '',
                        `desc` TEXT NOT NULL DEFAULT '',
                        `collect` INTEGER NOT NULL DEFAULT 0,
                        `fresh` INTEGER NOT NULL DEFAULT 0,
                        `top` INTEGER NOT NULL DEFAULT 0,
                        `chapter_id` TEXT NOT NULL DEFAULT '',
                        `super_chapter_id` TEXT NOT NULL DEFAULT '',
                        `user_id` TEXT NOT NULL DEFAULT '',
                        `share_user` TEXT NOT NULL DEFAULT '',
                        `zan` TEXT NOT NULL DEFAULT '',
                        `tags_json` TEXT NOT NULL DEFAULT '',
                        `banners_json` TEXT NOT NULL DEFAULT '',
                        `timestamp` INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent()
                )
                executeSql(
                    connection,
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_article_cache_key_articleId` ON `article` (`cache_key`, `articleId`)"
                )
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_article_cache_key_sort_order` ON `article` (`cache_key`, `sort_order`)"
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override suspend fun migrate(connection: SQLiteConnection) {
                executeSql(
                    connection, """
                    CREATE TABLE IF NOT EXISTS `tree` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `treeId` TEXT NOT NULL,
                        `cache_key` TEXT NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `name` TEXT NOT NULL DEFAULT '',
                        `course_id` TEXT NOT NULL DEFAULT '',
                        `order` TEXT NOT NULL DEFAULT '',
                        `parent_chapter_id` TEXT NOT NULL DEFAULT '',
                        `user_control_set_top` TEXT NOT NULL DEFAULT '',
                        `visible` TEXT NOT NULL DEFAULT '',
                        `children_json` TEXT NOT NULL DEFAULT '',
                        `timestamp` INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent()
                )
                executeSql(
                    connection,
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_tree_cache_key_treeId` ON `tree` (`cache_key`, `treeId`)"
                )
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_tree_cache_key_sort_order` ON `tree` (`cache_key`, `sort_order`)"
                )

                executeSql(
                    connection, """
                    CREATE TABLE IF NOT EXISTS `navigation` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `navId` TEXT NOT NULL,
                        `cache_key` TEXT NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `cid` TEXT NOT NULL DEFAULT '',
                        `name` TEXT NOT NULL DEFAULT '',
                        `articles_json` TEXT NOT NULL DEFAULT '',
                        `timestamp` INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent()
                )
                executeSql(
                    connection,
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_navigation_cache_key_navId` ON `navigation` (`cache_key`, `navId`)"
                )
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_navigation_cache_key_sort_order` ON `navigation` (`cache_key`, `sort_order`)"
                )

                executeSql(
                    connection, """
                    CREATE TABLE IF NOT EXISTS `hot_key` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `hotKeyId` TEXT NOT NULL,
                        `cache_key` TEXT NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `name` TEXT NOT NULL DEFAULT '',
                        `link` TEXT NOT NULL DEFAULT '',
                        `order` TEXT NOT NULL DEFAULT '',
                        `visible` TEXT NOT NULL DEFAULT '',
                        `timestamp` INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent()
                )
                executeSql(
                    connection,
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_hot_key_cache_key_hotKeyId` ON `hot_key` (`cache_key`, `hotKeyId`)"
                )
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_hot_key_cache_key_sort_order` ON `hot_key` (`cache_key`, `sort_order`)"
                )
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override suspend fun migrate(connection: SQLiteConnection) {
                executeSql(
                    connection, """
                    CREATE TABLE IF NOT EXISTS `project_tree` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `cache_key` TEXT NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `name` TEXT NOT NULL DEFAULT '',
                        `course_id` TEXT NOT NULL DEFAULT '',
                        `order` TEXT NOT NULL DEFAULT '',
                        `parent_chapter_id` TEXT NOT NULL DEFAULT '',
                        `user_control_set_top` TEXT NOT NULL DEFAULT '',
                        `visible` TEXT NOT NULL DEFAULT '',
                        `timestamp` INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent()
                )
                executeSql(
                    connection,
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_project_tree_cache_key_projectId` " +
                        "ON `project_tree` (`cache_key`, `projectId`)"
                )
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_project_tree_cache_key_sort_order` ON `project_tree` (`cache_key`, `sort_order`)"
                )

                executeSql(
                    connection, """
                    CREATE TABLE IF NOT EXISTS `coin_rank` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `cache_key` TEXT NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `username` TEXT NOT NULL DEFAULT '',
                        `nickname` TEXT NOT NULL DEFAULT '',
                        `coin_count` TEXT NOT NULL DEFAULT '',
                        `level` TEXT NOT NULL DEFAULT '',
                        `rank` TEXT NOT NULL DEFAULT '',
                        `timestamp` INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent()
                )
                executeSql(
                    connection,
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_coin_rank_cache_key_userId` ON `coin_rank` (`cache_key`, `userId`)"
                )
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_coin_rank_cache_key_sort_order` ON `coin_rank` (`cache_key`, `sort_order`)"
                )
            }
        }

        /** 仅升级版本号：User → UserEntity 类名变更，表结构未变。 */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override suspend fun migrate(connection: SQLiteConnection) {
                // no-op: table structure unchanged
            }
        }

        /** 移除 article 缓存表：文章列表已改为纯网络分页，不再需要 Room 缓存。 */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override suspend fun migrate(connection: SQLiteConnection) {
                executeSql(connection, "DROP TABLE IF EXISTS `article`")
            }
        }

        /** 重命名 navigation 表为 home_nav，并同步重建索引名以匹配新 schema。 */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override suspend fun migrate(connection: SQLiteConnection) {
                executeSql(connection, "ALTER TABLE `navigation` RENAME TO `home_nav`")
                executeSql(connection, "DROP INDEX IF EXISTS `index_navigation_cache_key_navId`")
                executeSql(
                    connection,
                    "DROP INDEX IF EXISTS `index_navigation_cache_key_sort_order`"
                )
                executeSql(
                    connection,
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_home_nav_cache_key_navId` ON `home_nav` (`cache_key`, `navId`)"
                )
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_home_nav_cache_key_sort_order` ON `home_nav` (`cache_key`, `sort_order`)"
                )
            }
        }

        /** 移除 coin_rank 缓存表：积分排行榜已改为纯网络分页，不再需要 Room 缓存。 */
        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override suspend fun migrate(connection: SQLiteConnection) {
                executeSql(connection, "DROP TABLE IF EXISTS `coin_rank`")
            }
        }

        /**
         * 新增 otp_account 表：Authenticator（TOTP）账户。
         *
         * `secret_cipher` 只存密文（IV||cipherText，见 `AesGcmCipher`），明文密钥不落库。
         */
        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override suspend fun migrate(connection: SQLiteConnection) {
                executeSql(
                    connection, """
                    CREATE TABLE IF NOT EXISTS `otp_account` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `issuer` TEXT NOT NULL,
                        `account_name` TEXT NOT NULL,
                        `secret_cipher` BLOB NOT NULL,
                        `algorithm` INTEGER NOT NULL,
                        `digits` INTEGER NOT NULL,
                        `period` INTEGER NOT NULL,
                        `type` INTEGER NOT NULL,
                        `counter` INTEGER NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `created_at` INTEGER NOT NULL
                    )
                """.trimIndent()
                )
                executeSql(
                    connection,
                    "CREATE INDEX IF NOT EXISTS `index_otp_account_sort_order` ON `otp_account` (`sort_order`)"
                )
            }
        }

        /**
         * user 表 PII 字段加密（见 `UserFieldCipher`，密文以 `v1:` 开头）。
         *
         * 历史明文行就地加密；加密失败（Keystore 不可用、行内容异常）则删除该行。
         * 整个流程再包一层兜底：**迁移失败绝不能让数据库打不开** —— user 行只是
         * 登录后的展示缓存（`token` 本就不落库），清空后重新登录即可重建。
         */
        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override suspend fun migrate(connection: SQLiteConnection) {
                try {
                    encryptExistingUserRows(connection)
                } catch (e: Exception) {
                    Log.e(TAG, "MIGRATION_15_16 failed, clear user table to keep db openable", e)
                    executeSql(connection, "DELETE FROM user")
                }
            }
        }

        /** 把历史明文行就地加密；单行加密失败则删除该行，不把明文留在库里。 */
        private fun encryptExistingUserRows(connection: SQLiteConnection) {
            val rows = ArrayList<UserRow>()
            connection.prepare("SELECT id, username, nickname, icon FROM user").use { stmt ->
                while (stmt.step()) {
                    rows.add(
                        UserRow(
                            id = stmt.getLong(0),
                            username = stmt.getTextOrNull(1),
                            nickname = stmt.getTextOrNull(2),
                            icon = stmt.getTextOrNull(3),
                        )
                    )
                }
            }
            if (rows.isEmpty()) return
            val cipher = UserFieldCipher()
            rows.forEach { row ->
                val encrypted = runCatching {
                    listOf(row.username, row.nickname, row.icon).map { cipher.encryptToText(it) }
                }.getOrNull()
                if (encrypted == null) {
                    connection.prepare("DELETE FROM user WHERE id=?").use { stmt ->
                        stmt.bindLong(1, row.id)
                        stmt.step()
                    }
                } else {
                    connection.prepare(
                        "UPDATE user SET username=?, nickname=?, icon=? WHERE id=?"
                    ).use { stmt ->
                        stmt.bindTextOrNull(1, encrypted[0])
                        stmt.bindTextOrNull(2, encrypted[1])
                        stmt.bindTextOrNull(3, encrypted[2])
                        stmt.bindLong(4, row.id)
                        stmt.step()
                    }
                }
            }
        }

        /** user 表的待加密行（仅迁移期使用，不是 Room 实体）。 */
        private data class UserRow(
            val id: Long,
            val username: String?,
            val nickname: String?,
            val icon: String?,
        )

        private fun SQLiteStatement.bindTextOrNull(index: Int, value: String?) {
            if (value == null) bindNull(index) else bindText(index, value)
        }

        /**
         * 可空读取：Room3 的 `SQLiteStatement.getText` 对 NULL 列直接抛
         * `NullPointerException: getString(...) must not be null`（与 Cursor 语义不同），
         * 必须先判 `isNull`。历史行的 `icon` 为 NULL 时曾因此让整段迁移崩掉。
         */
        private fun SQLiteStatement.getTextOrNull(index: Int): String? =
            if (isNull(index)) null else getText(index)

        private fun executeSql(connection: SQLiteConnection, sql: String) {
            val statement = connection.prepare(sql)
            statement.use { statement ->
                statement.step()
            }
        }

        /**
         * 生产环境注册的全部迁移。升级 [Database.version] 时必须在此追加对应迁移，
         * 并导出新 schema；`AppDatabaseMigrationTest` 以此列表校验迁移链完整且结果与 schema 一致。
         */
        internal val MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
        )

        /** 构建数据库实例（由 Hilt DatabaseModule 调用并持有单例）。 */
        fun build(context: Context): AppDatabase {
            val builder = Room.databaseBuilder(context, AppDatabase::class.java, "app_database")
            // Room 只提供 vararg 重载，逐个注册以免 `*MIGRATIONS` 展开
            MIGRATIONS.forEach { builder.addMigrations(it) }
            return builder.build()
        }

    }
}
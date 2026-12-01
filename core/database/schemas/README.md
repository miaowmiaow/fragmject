# Room schema 版本说明

本目录由 Room Gradle 插件导出，`AppDatabaseMigrationTest` 以这些 JSON 作为迁移基线。

## 为什么缺少 5.json / 7.json

- `5.json` 曾被错误覆盖为与 `6.json` 相同的内容（`User` 已无 `dark_theme`），不能代表 v5。
  仓库删除了这份不可信基线，而不是用错误 schema 让迁移测试「看起来通过」；
  v5 的真实结构由 4→5 迁移代码与 4→6 整链用例覆盖。
- `7.json` 从未导出（v7 只增加 `User.icon`），6→8 整链用例覆盖 6→7→8。

## 约束

- 不要手工伪造 5/7 schema；如需补齐，必须从对应历史 commit 用 Room 重新导出。
- 新增版本必须导出对应 JSON，并在 `AppDatabaseMigrationTest` 中添加整链用例。
- 迁移测试使用生产同一份 `AppDatabase.MIGRATIONS`，不得在测试里另拼一份。

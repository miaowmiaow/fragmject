# ADR-0001：共享协议模型单层落点（不拆 DTO / 领域模型 / UI 模型）

- **状态**：已接受（Accepted）
- **归档日期**：2026-10-26
- **修订**：v2（2026-12-22）事实勘误，决策不变；原文 §1–§8 保留不改写，与 §9 冲突处一律以 §9 为准
- **适用范围**：`core:model` 及其所有消费方（domain / data-contract / data-repository / network / ui / feature）
- **决策落点**：`docs/layering.md` §一、`dependencies-policy.md` §5、`ArchitectureTest` 规则 29（另有规则 30，见 §9.5）

## 1. 决策

1. `core:model` 是**共享协议模型**（服务端响应体形状）的唯一落点。`Article` / `ArticleData` / `Banner` / `User` 等类直接作为协议模型使用，不额外引入 `*Dto` 层。
2. 不为同一份服务端响应在 `core:domain` 复制一份同构「领域模型」，也不在 `core:data-repository` 建立 DTO→领域模型的逐字段 mapper。
3. 唯一允许的第二层模型是 **UI 模型**：`core:ui` 的 `ArticleFeedMapper` 把 `Article` 收敛为 `FeedCardUIState`，Composable 只消费 UI 模型。

> 一句话：**一层协议模型 + 一层 UI 模型**，不做三套模型与两段映射。

## 2. 约束依据（不是偏好，是硬约束）

| 约束 | 出处 | 后果 |
|---|---|---|
| `:core:domain` 只允许依赖 `:core:model` | `FragmjectAndroidDependencyGuardPlugin.CORE_ALLOWED_DEPENDENCIES` | DTO 移出 `model` 后，`domain` 无法引用，7 个 Repository 端口签名 `Flow<PagingData<Article>>` 立刻断裂 |
| `:core:data-contract` 只允许依赖 `:core:model` | 同上 | DTO 放 data-contract 也无法被 domain 看到 |
| `feature:*:impl` 的 core 白名单 9 项，不含 `data-contract` / `network` | `FEATURE_ALLOWED_CORE_DEPENDENCIES` | DTO 即便下沉，feature 侧也不可见，仍需经 model 转手 |
| `core:domain` → 数据模块禁止 | Gradle R1 + `ArchitectureTest` 规则 1 | 让 domain 直接依赖 data-contract 的写法会被双重拦截 |

**推论**：任何「DTO 移出 `core:model`」的方案，实际形态必然是「在 `core:domain` 再造一个 `Article`」——即两份 36 字段的同构类 + 一段逐字段 mapper。这正是 `dependencies-policy.md` §5 明确否决的「机械三套映射」。

## 3. 被否决的方案

### B1（否决）：`Article`/`ArticleData` 下沉为 `core:network`（或 `data-contract`）DTO + mapper

- 形态：`ArticleDto` 承载 wire 形状，`core:model` 保留领域 `Article`，`data-repository` 加 36 字段 mapper。
- 否决理由：
  1. **架构上不自洽**：`domain` 只能依赖 `model`，领域端口无法表达 DTO；要么违规依赖 data-contract，要么在 domain 复制模型。
  2. **改动面与收益失衡**：`Article` 命中 63 个文件 / 163 处引用（domain 10、data-repository 19、feature 24、ui 5、data-contract 1、network 1 等），而新增的隔离在 UI 侧早已由 `FeedCardUIState` 提供。
  3. **静默数据丢失风险**：36 字段手抄 mapper，服务端新增字段时只会「读到默认值」，编译器与测试都不报错。
  4. **守卫成本**：`compose_stability_config.conf` 以 `core.model.Article` / `ArticleData` 登记稳定性，类一移动，`FragmjectAndroidStabilityCheckPlugin` 的幽灵类检查即失败，需连带重排。

### B2（否决）：DTO 放 `network`，`domain` 内自建 `Article`

- 否决理由：与 B1 相同成本，且额外产生两个同名类（`core:model.Article` 与 `core:domain.Article`），import 极易错选，评审与排障成本长期存在。

### B3（不否决，但不建议）：仅把分页信封 `ArticleData` 下沉到 `core:data-contract`

- 形态：`ArticleData` 移入 data-contract，`Article` 留在 `core:model`。
- 评价：与 `docs/layering.md` 表格「data-contract 承载 HTTP 响应模型」一致，36 处 / 6 文件，domain 与 feature 零引用，**技术上可行**。
- 不列为当前动作的理由：收益仅为「`core:model` 少一个纯 wire 信封类」，不改变任何能力边界，也不解决本文 §4 的真实问题；如要做，属独立小 PR，不需要重开架构讨论。

## 4. 实测数据（成本与收益的量化基线）

统计口径：`--include="*.kt"`，排除 `build/`，整词匹配。

**快照日期：2026-10-26。** 数字会随代码演进；结论只依赖量级（100+ 引用、60+ 文件、13 个死字段），不依赖精确值——量级若发生数量级变化，按 §5 重新评估。

| 指标 | 数值 |
|---|---|
| `Article` 引用 | 163 行 / 63 文件 |
| ↳ 分布 | domain 10、data-repository 19、feature 24、ui 5、contract 1、network 1、model 3 |
| `ArticleData` 引用 | 36 行 / 6 文件（**domain / feature 零引用**，仅限适配器层） |
| `Article` 字段总数 | 36 |
| 生产代码零引用字段 | 13：`apkLink` `audit` `canEdit` `descMd` `niceShareDate` `projectLink` `publishTime` `realSuperChapterId` `selfVisible` `shareDate` `superChapterId` `tags` `viewType` |
| UI 侧隔离 | `FeedCard` 只消费 `FeedCardUIState`，wire 字段不进 Composable 状态 |

**结论**：「协议字段污染领域」的真实成因是 `Article` 里有 13 个死字段，而不是缺少 DTO 层。对症处理是瘦身，不是加层。

## 5. 重启讨论的触发条件（缺一不可）

只有在**满足以下任一条**时，才重新开启本议题；不满足时，评审直接引用本 ADR 关闭：

1. **出现第二个协议源**：同一领域模型需要同时承载多种 wire 形态（GraphQL / 本地 mock 协议 / 多后端），单模型无法表达。
2. **字段语义冲突**：服务端字段语义变更，导致领域语义与 wire 语义无法共存（如 `id` 类型变化、必填性变化、同一字段两义）。
3. **物理隔离需求**：`core:model` 需要独立发布或对外复用（`dependencies-policy.md` §6.2 条件③）。
4. **协议模型膨胀到无法维护**：`core:model` 中单个模型类的**零引用字段占比 ≥ 50%**，且已尝试字段瘦身 / UI 投影仍无法缓解。

> 条件 4 的定标说明：不能用「字段总数 ÷ 领域使用字段数」做判据——那样当前 `Article`（36 字段 vs 约 15 个参与 UI 映射）已达 2.4 倍，会与 §3 的否决结论自相矛盾。零引用字段占比是**死重**的直接度量，当前为 13/36 ≈ 36%，未触发。

## 6. 提案门槛（举证责任转移）

本议题此前反复出现的根因是「提出成本为零」。自本 ADR 起：

- 提案人必须在本文件 §3 追加一行「被否决/新增方案」，并**针对 §5 的某一条触发条件给出证据**（具体接口、字段、需求编号）。
- 未提供触发条件证据的提案，review 中引用本 ADR 即可关闭，不需要重新论证。
- 提案一旦被接受，本文件状态改为 `Superseded by ADR-XXXX`，并保留原文（历史不可改写）。

**评审可直接复用的一句话**：
> 该问题已定案为 ADR-0001：`core:model` 为共享协议模型唯一落点，`domain` 只能依赖 `model` 使 DTO 拆分必然产生双份同构模型（163 处引用 / 63 文件）。按 §5，需提供触发条件证据才重开讨论。

## 7. 执行方式（防止决议漂移）

| 手段 | 位置 | 作用 |
|---|---|---|
| 代码锚点 | `core:model/.../Article.kt` 类 KDoc | 读代码的人第一眼看到决策与 ADR 链接 |
| 可执行守卫 | `ArchitectureTest` 规则 29「no dto variants of shared protocol models」 | 新增 `*Dto`/`*DTO` 类直接 fail，把「重新提案」变成一次显式的守卫变更 |
| 评审入口 | `.github/pull_request_template.md` 自检项 | 模型分层变更在 PR 提交时就被要求对照 §5 |
| 单一论述源 | `dependencies-policy.md` §5、`docs/layering.md` §一 | 只保留指向本 ADR 的引用，不再各自复述，避免两处口径漂移 |

## 8. 后果（主动接受的成本）

本决策不是零成本，以下代价是有意接受的，评审时不必再作为新问题提出：

| 代价 | 表现 | 缓解方式 |
|---|---|---|
| 协议膨胀通道 | `core:model` 里可有 13 个零引用字段（`apkLink` 等），服务端加字段会直接进领域模型 | 字段瘦身是独立小 PR（本 ADR 不覆盖）；§5 条件 4 为膨胀设了 50% 死字段红线 |
| 协议变更波及 UI | 服务端字段改名会直接影响 `ArticleFeedMapper` | 该文件是唯一翻译点，改动集中；补 json fixture 契约测试优于加 DTO 层 |
| 稳定性配置需人工同步 | 新增 model 类若未登记进 `compose_stability_config.conf`，稳定性/强跳过策略会静默退化 | `verifyComposeStabilityConfig` 做双向校验：配置中的类必须存在，`core/model` 中满足条件的稳定数据类必须登记；有意不登记的类见 `ComposeStabilityConfigValidator.defaultExcludedTypes`。语义误标（如把可变类登记为稳定）仍靠人工 review |
| 语义双职 | 同一类同时承担 wire 形状与领域语义 | `Article` / `ArticleData` 的 KDoc 标注 wire 来源；出现语义冲突即命中 §5 条件 2 |

## 9. 修订记录

### 9.0 v2（2026-12-22）：事实勘误，决策结论不变

核对依据：2026-12-22 仓库代码（HEAD `008f504b`）与配置。本节只更正与现状不符的引用、数字和措辞，不改变 §1 的决策与 §3 的方案否决结论。原文中下列陈述已被取代：§2 出处符号与白名单项数、§4 量化基线、§4 死字段数、§5 定标说明中的“13/36 ≈ 36%，未触发”、§6 引用的“163 处引用 / 63 文件”、§1.3 的“唯一允许的第二层模型”、§7 只列规则 29 的守卫描述。

#### 9.1 依赖约束的出处与白名单（取代 §2 表格出处列与“9 项”）

- `FragmjectAndroidDependencyGuardPlugin.CORE_ALLOWED_DEPENDENCIES` / `FEATURE_ALLOWED_CORE_DEPENDENCIES` 两个常量已不存在：2026-12-17 架构守卫单源化重构（`cdb164a6`）后，依赖白名单统一落在 `config/architecture-policy.json`（`coreBase`、`coreExceptions`、`featureAllowedCore`），由 `build-logic/.../ArchitecturePolicy.kt`（`ArchitecturePolicyLoader.RELATIVE_PATH = "config/architecture-policy.json"`）解析、`GuardRules.kt:77-97` 校验。
- `feature:*:impl` → `core:*` 白名单当前为 **8 项**：`:core:designsystem`、`:core:domain`、`:core:image-editor`、`:core:model`、`:core:navigation-contract`、`:core:navigation-runtime`、`:core:ui`、`:core:webview`。
- 约束结论仍然成立：`:core:domain`、`:core:data-contract` 的 `coreBase` 仍只有 `:core:model`；`featureAllowedCore` 仍不含 `:core:data-contract` / `:core:network`；`ArchitectureLayeringTest.kt:30` 规则 1 仍在。

#### 9.2 引用量基线（取代 §4 数值、分布与 §6 引用话术中的旧数字）

统计口径：`*.kt` 整词匹配 `\bArticle\b` / `\bArticleData\b`，排除 `build/`，含测试代码。

| 指标 | 2026-10-26（原文） | 2026-12-22（现状） |
|---|---|---|
| `Article` | 163 行 / 63 文件 | **177 行 / 68 文件** |
| `Article` 分布（行） | domain 10、data-repository 19、feature 24、ui 5、contract 1、network 1、model 3 | core 96（data-repository 42、domain 24、ui 14、database 6、model 6、data-contract 2、network 2）、feature 76、app 5 |
| `ArticleData` | 36 行 / 6 文件 | **41 行 / 10 文件**（domain / feature 仍零引用） |
| `Article` 字段总数 | 36 | 36（定义自 2026-10-27 后未改） |

新增消费方：`core:database`（`HomeNavMapping.kt` 用 Gson 持久化 `List<Article>`）与 `:app`。量级结论（100+ 引用、60+ 文件）不变。

#### 9.3 零引用字段统计纠偏（取代 §4“13 个死字段”与 §5 定标说明）

原文的 13 个来自字段名全文匹配，会把其他类的同名字段（如 `Tree.visible`、`WebView host`、`OtpType.type`、`ProjectTreeEntity.courseId`、`AppDatabase` 建表 SQL 中的 `zan` 列）误计为引用，口径有缺陷。

按生产代码对 `Article` 实例的实际成员读取重新统计：

- **被读取的字段 15 个**：`author`、`shareUser`、`userId`、`id`、`title`、`desc`、`niceDate`、`link`、`chapterId`、`superChapterName`、`chapterName`、`envelopePic`、`fresh`、`top`、`collect`（集中在 `core/ui/.../ArticleFeedMapper.kt` 与 `Article.id` 的 key/缓存用法）。
- **零引用字段 21 个**：原 13 个（`apkLink`、`audit`、`canEdit`、`descMd`、`niceShareDate`、`projectLink`、`publishTime`、`realSuperChapterId`、`selfVisible`、`shareDate`、`superChapterId`、`tags`、`viewType`）**加上** `banners`、`courseId`、`host`、`origin`、`prefix`、`type`、`visible`、`zan`。
- 占比：**21/36 ≈ 58.3%**（原文记为 13/36 ≈ 36%，已过时）。

**待拍板冲突**：58.3% 已越过 §5 条件 4 的 50% 比例线；但条件 4 还有第二子句“且已尝试字段瘦身 / UI 投影仍无法缓解”——字段瘦身尚未执行（`Article` 仍为 36 字段），UI 投影（`ArticleFeedMapper`）已存在但未移除死字段。因此本 ADR 不在此单方宣布“已触发”或“未触发”；需拍板：按 §5 条件 4 重开模型议题，还是先执行 §8 已定义为独立小 PR 的字段瘦身后再评估。

#### 9.4 模型层次措辞（限定 §1.3 与 §2 推论）

§1.3“唯一允许的第二层模型是 UI 模型”应限定为**协议模型范围内**。现状另外存在两类非协议模型，均不构成对 §1 决策的违反：

- `core:database` 的持久化模型层（`UserEntity`、`ProjectTreeEntity` 等 + `toDomain` / `toEntity`，规则 30 KDoc 明确豁免 `*Entity`，与协议形状映射无关）；
- `core:domain` 的本层值对象/状态（`OtpAccount`、`PetSettings`、`AlbumImage`、`DiagnosticsLog` 等，非服务端响应体复制）。

#### 9.5 守卫与执行方式（补充 §7）

- 除规则 29（`ArchitectureModelTest.kt:48`）外，已有规则 30（`ArchitectureModelTest.kt:71`，禁止在 `core:model` 之外声明同名模型类，用于拦截 §3 B2 的“原样复制”）。
- Konsist 架构测试已拆分到 `ArchitectureModelTest` / `ArchitectureLayeringTest` 等文件，规则编号保持不变。
- §7 其余锚点核对仍有效：`core/model/.../Article.kt:4` KDoc 链接、`.github/pull_request_template.md:11` 引 §5、`compose_stability_config.conf` 登记 `Article` / `ArticleData` / `ArticleTag`、`verifyComposeStabilityConfig` 双向校验（含 `ComposeStabilityConfigValidator.defaultExcludedTypes`）。

#### 9.6 §5 触发条件现状一览（2026-12-22）

| 条件 | 状态 |
|---|---|
| 1. 第二个协议源 | 未触发：单一 `BuildConfig.BASE_URL` + Retrofit，无 GraphQL / 多后端 |
| 2. 字段语义冲突 | 未触发：`Article` 定义未变 |
| 3. 物理隔离需求 | 未触发：`core:model` 无 publishing / maven-publish 配置 |
| 4. 零引用字段占比 ≥ 50% | **比例线已越过（21/36 ≈ 58.3%），第二子句待拍板**；见 §9.3 |

# 技术改进待推进清单

- **状态**：条目 2 已完成（v1 + v2，2026-12-01）；条目 1 待触发；条目 3 待开工
- **记录日期**：2026-12-01
- **最近更新**：2026-12-10 补登 Compose 稳定性配置反向校验（§3）
- **来源**：条目 1、2 来自 Now in Android 模块化对照（本地快照 `2982e63c`）之后判定「值得借鉴、当前不排期」的两项；条目 3 是 ADR-0001 §8 遗留待办的正式落点
- **维护约定**：只收「已判定值得做、尚未开工」的事项；已定案写 ADR，已否决写进 [`dependencies-policy.md`](./dependencies-policy.md) 或对应文档，不在此堆叠。

> **判定边界**：Now in Android（下称 NIA）是示例仓库，模块边界靠约定插件注入依赖 + 代码评审维持，没有 Gradle 守卫、也没有 Konsist 一类的架构测试。本项目已有 `verifyModuleDependencies`（挂在 `check`，见 `build.gradle.kts:50`；CI 见 `.github/workflows/ci.yml:81`）与 `ArchitectureTest` 强制矩阵。因此**只借鉴它的两个工程化做法，不借鉴它的模块合并与依赖注入方式**——合并类结论见文末「已评估但不做」。

---

## 1. 测试模块命名约定：`X-test` / `-testing`

### 1.1 现状

全仓测试共享代码只有 `core:testing` 一个模块：

- 内容极少：`MainDispatcherRule.kt`、`AuthTestFakes.kt`（`AuthGateway` / `UserRepository` / `CookieStore` 三个端口的替身），共 2 个文件。
- 消费方 10 个：`core:domain` 的 test 配置 + 9 个 `feature:*:impl` 的 test 配置，全部走 `testImplementation`。
- 该模块**不在** `TEST_ONLY_MODULES`（当前该集合只有 `:benchmark`），因此它自己的 `core:testing → core:domain` 边仍被矩阵校验；这条边登记在 `coreExceptions`（`config/architecture-policy.json`）与 `dependencies-policy.md` §6.6。这是有意为之，不要顺手把它塞进 `TEST_ONLY_MODULES`。

### 1.2 要借用的约定（NIA 形态）

| 形态 | 命名 | 内容 | 消费方式 |
|---|---|---|---|
| 模块专属替身 | `X-test`，与 `X` 成对 | 该模块端口/适配器的内存实现（fake、假 DAO、MockWebServer 规则） | 只 `testImplementation` |
| 跨模块 harness | `-testing` | JUnit 规则、测试运行器、跨模块共享的 fake | 只 `testImplementation` |
| 构建装配 | 按用途命名（NIA 的 `ui-test-hilt-manifest`） | 只含 manifest / 依赖声明，无代码 | `androidTestImplementation` |

NIA 的对应实例：`core:data-test`（`api(core:data)` + hilt testing）、`core:datastore-test`、`sync:sync-test`、`core:testing`、`core:screenshot-testing`（Roborazzi + Compose UI Test bundle）、`ui-test-hilt-manifest`（只有一个 `AndroidManifest.xml`）。

### 1.3 为什么不现在拆

- 2 个文件、1 条 core 依赖，撑不起 §6.2 的任何一条门槛；按 §6.2 应「用包组织」。
- 现在拆只会多出一个模块 + 一条矩阵登记，守卫能力没有增加。

### 1.4 将来落地的触发条件（任一）

1. `core:testing` 文件数超过约 8 个，或开始引入只有某个模块才需要的重型测试依赖（Room in-memory、MockWebServer、Robolectric 专属配置）。
2. 某个 fake 需要 `api` 暴露 feature 不可见的模块（如 `core:data-repository`），导致 `core:testing` 的公开面被迫膨胀——这是最强的拆分信号，因为它会污染所有消费者的 test classpath。
3. 某个模块的测试替身与该模块强耦合（如数据库 schema 迁移测试、网络 DTO 映射测试），放进通用 harness 会形成反向依赖。

### 1.5 落地时的接入清单（避免漏改导致守卫红）

1. `settings.gradle.kts` 增加 `include(":core:xxx-test")`。
2. 在 `config/architecture-policy.json` 的 `modules` 与 `coreBase` 增加该模块一行（无依赖时写 `[]`）。原因：模块内部的 `api(project(...))` 属于**生产配置**的边，守卫会采集；不登记即失败。
3. 它的 core→core 边二选一：常规边直接列进 `coreBase`；登记例外则写 `coreExceptions`（带 `reason`）并运行 `./gradlew updateArchitectureDocs` 同步 `dependencies-policy.md` §6.6（`core:testing → core:domain` 走的是后者）。规则 31（`ArchitectureGuardTest.kt`）双向校验，缺一侧就红。
4. **不要**把测试模块加进 `TEST_ONLY_MODULES`：加进去会跳过它自己的边校验，也会把它从所有依赖边里过滤掉；该集合是为「不产出生产代码、且边无架构意义」的模块准备的（`:benchmark`），测试替身模块不属于此类。
5. 消费方无需改白名单：守卫的 `declaredProjectDependencies` 跳过名称含 `test` 的配置，`feature:*:impl` 的 `testImplementation(project(":core:xxx-test"))` 不会被 R8 拦截。但若有人误在 `implementation`（生产配置）里引入测试模块，R8 会失败——这正是不放进 `TEST_ONLY_MODULES` 的价值。
6. 替身代码放 `src/main`（与 `core:testing` 一致），不要放 `src/test`；放 `src/test` 的代码无法被其他模块的 test 配置消费。

### 1.6 验收标准

- `./gradlew verifyModuleDependencies` 通过，`./gradlew :app:testDebugUnitTest --tests "*Architecture*"` 通过。
- `./gradlew :app:dependencies --configuration debugRuntimeClasspath` 中不出现任何 `*-test` 模块。
- 新增模块在 `docs/dependencies-policy.md` §6.6 有登记行（若属例外）或矩阵中有常规边（若属常规）。

---

## 2. 依赖图自动生成（`graphDump` / `graphUpdate`）

### 2.0 完成情况（2026-12-01，v1 + v2）

已落地，产物与入口：

| 项 | 位置 |
|---|---|
| 共享采集模型 | `build-logic/convention/.../ModuleDependencyModel.kt`（`GuardModel` / `collectGuardModel` 提为 `internal`） |
| 任务与渲染器 | `build-logic/convention/.../DependencyGraphTask.kt`（`GraphDumpTask` / `GraphUpdateTask` / `DependencyGraphRenderer`） |
| 任务注册 | `FragmjectAndroidDependencyGuardPlugin`：`graphDump` 与 `graphUpdate` 共用 `model.edges`，不挂 `check` |
| 本地产物 | `build/graph/dependencies.mmd`（`./gradlew graphDump`） |
| 仓库内文档 | `docs/graphs/dependencies.md`（`./gradlew graphUpdate`），带 `<!--region graph-->` 标记 |
| CI | `.github/workflows/ci.yml` 在 Architecture guards 之后执行 `graphUpdate` 并 `git diff --quiet` |
| 单测 | `build-logic/convention/src/test/kotlin/.../DependencyGraphTest.kt`（边集合、分组、确定性、LF 行尾） |

实现时补了一个计划外但必要的过滤：Gradle 会为 `include(":feature:home:api")` 自动创建中间项目
`:feature`、`:feature:home`，它们没有 build 文件与源码。采集模型现在跳过这类项目，
否则图上会出现一批无边的幽灵节点（实测节点数从 48 降到 37：1 `:app` + 16 `core` + 9 api + 9 impl + `:security` + `:shell`）。

验收结果：`verifyModuleDependencies` 通过；`graphDump` 与 `graphUpdate` 的 Mermaid 正文逐字节一致；
连续两次 `graphUpdate` 产物无差异（幂等）；边数 125。

### 2.1 现状（立项时，已被 §2.0 取代）

> 本节记录立项时「没有可读的图」的状态，结论已由 §2.0 的落地结果取代，保留仅作背景。

模块依赖信息目前有两个来源，但**没有可读的图**：

- `VerifyModuleDependenciesTask` 的 `moduleEdges`：配置阶段（`projectsEvaluated`）采集的直接 `ProjectDependency` 边，纯字符串输入，已兼容配置缓存。
- `ArchitectureTest` 规则 31：校验 `dependencies-policy.md` §6.6 与 `coreExceptions`（`config/architecture-policy.json`）双向一致。
- `docs/layering.md`、`dependencies-policy.md` 里的结构图是**手写 ASCII**，改边之后不会自动更新；目前靠规则 31 只能保证「例外表」不漂移，保不了图。

NIA 的做法：`build-logic/convention/.../Graph.kt` 提供 `graphDump`（写到 `build/mermaid/graph.txt`）与 `graphUpdate`（把 Mermaid 写进各模块 `README.md` 的 `<!--region graph-->` 区间），CI 执行 `graphUpdate` 后比对 `git diff`，不一致即失败。

### 2.2 目标形态

> 下表是立项时的目标形态；v2 已于 2026-12-01 全部落地（见 §2.0），保留原文仅作设计记录。

| 任务 | 行为 | 产物 |
|---|---|---|
| `graphDump` | 从现有守卫模型生成图，不写仓库文件 | `build/graph/dependencies.mmd` |
| `graphUpdate`（v2，已完成） | 同上，并写回 `docs/graphs/*.md` 的 `<!--region graph-->` 区间 | 仓库内可 diff 的文本 |
| CI（v2，已完成） | `graphUpdate` 后 `git diff --exit-code`，过期即失败并提示命令 | — |

### 2.3 设计约束（与 NIA 的差异，必须遵守）

1. **边的口径必须与守卫一致**：只采直接声明的 `ProjectDependency`，跳过测试配置与 `TEST_ONLY_MODULES`。不得为了画图改用约定插件注入依赖——那会让图与白名单各说一套，而本项目的白名单只认直接声明边。
2. **图不承担合法性判定**：合法性仍由 `verifyModuleDependencies` + `ArchitectureTest` 负责。图只回答「谁依赖谁」，不回答「是否允许」。两个任务不要合并，避免校验任务的输入指纹被可视化产物污染。
3. **保持配置缓存兼容**：沿用 `projectsEvaluated` 采集 + 纯字符串输入的模式，执行期不得访问 `Project` / `Configuration` / `subprojects`。
4. **输出必须是文本**：Mermaid 或 DOT 均可，禁止 PNG/SVG（二进制无法 review、diff 无意义）。
5. **v1 只画边**：当前 `GuardModel.edges` 是 `Map<String, List<String>>`，丢失了 `api` / `implementation` 的类型。若要区分边类型，需要把采集模型扩展为「带 configuration 名的边」，属于额外改动；v2 未包含，仍属可选增强。

### 2.4 实现要点（已按此落地）

- 在 `build-logic/convention` 新增 `GraphDumpTask`；把 `FragmjectAndroidDependencyGuardPlugin.kt` 中的 `collectGuardModel` 提为 `internal`，或让插件把同一个 `GuardModel` 同时喂给守卫任务与图任务，避免两处采集逻辑分叉。
- 节点按 `:app` / `:core:*` / `:feature:*:api` / `:feature:*:impl` 分组，`:security`、`:shell` 单列，`:benchmark` 不出现（测试专用）。
- 单测直接对比「图任务拿到的边集合」与「守卫任务拿到的边集合」相等，防止两个任务漂移。

### 2.5 触发条件

- 一个迭代内改 `config/architecture-policy.json` 的矩阵 ≥ 3 次，或新增/删除模块 ≥ 2 个。
- 新人/评审反复问「谁依赖谁」，或文档图与实际结构对不上被发现。

### 2.6 验收标准

- `./gradlew graphDump` 产物中的边集合与 `./gradlew verifyModuleDependencies` 使用的 `moduleEdges` 完全一致（单测覆盖）。
- 图中包含 16 个 `core:*`、9 个 `feature:*:api`、9 个 `feature:*:impl`、`:app`、`:security`、`:shell` 节点；不含 `:benchmark`。
- 二期已启用：图过期时 CI 失败，错误信息给出 `./gradlew graphUpdate`。

---

## 3. Compose 稳定性配置反向校验（源码 → 配置）

### 3.1 现状

`FragmjectAndroidStabilityCheckPlugin` 目前只做「配置 → 源码」的幽灵类检查：`compose_stability_config.conf` 里的每个类必须在 `core/model/src/main` 找到声明（`FragmjectAndroidStabilityCheckPlugin.kt:59`）。反向缺失：新增数据类未登记进 conf 时任务仍然通过，Compose 编译器按不稳定处理，强跳过与重组优化**静默退化**，没有编译错误、也没有测试红灯。ADR-0001 §8 已把这条列为主动接受的成本并注明「已登记为待办」；本文补上正式载体（2026-12-10）。

### 3.2 目标

- 扫 `core/model/src/main` 的类型声明，凡满足「所有字段为 `val` 且字段类型不可变」的数据类，必须出现在 conf；缺失即失败，报错给出类名与「追加到 `compose_stability_config.conf`」。
- 保留现有幽灵类检查，两个方向共用同一份配置解析。
- 不新增 CI 步骤：任务已挂在 `check`（`build.gradle.kts:50`）与 CI（`.github/workflows/ci.yml:83`）。

### 3.3 为什么不能直接要求「所有 data class 必须登记」

- 规则要求含 `var` 或可变集合的类**不得**登记（否则重组会被跳过），现有有意排除项包括 `Coin`（`var username`）、`MyCoin`、`CoinRankData`、`MyCoinData`、`ShareArticle`（持有 `Coin`）等。
- 插件当前按正则匹配声明，不做类型推导，无法自动判断可变性；因此反向校验需要一份**显式排除清单**，并校验清单内的类真实存在，防止排除清单腐化。
- 新增数据类若同时漏登记、又被误加进排除清单，仍只能靠评审发现。这是该检查的边界，不要把它当成稳定性语义正确性的证明。

### 3.4 验收标准

- 新增一个稳定数据类但不登记 → `./gradlew verifyComposeStabilityConfig` 失败，错误信息含类名与修复方式。
- 删除排除清单中的类 → 任务失败（排除项失效必须显式清理）。
- 当前 conf 与排除清单下任务通过；`./gradlew verifyModuleDependencies` 与 `:app:testDebugUnitTest --tests "*Architecture*"` 不受影响。

---

## 4. 已评估但不做（避免后人重开）

| 候选 | 结论 | 自含理由 |
|---|---|---|
| 合并 `core:data-contract` → `core:data-repository` | 不做 | `network` / `database` 实现 `data-contract` 里的适配器端口，`data-repository` 消费这些端口且**不反向依赖** network/database。合并后适配器必须依赖仓库实现，DIP 箭头反转，且 `RepositoryImpl` 对网络层可见。NIA 能合是因为它的适配器接口随实现放在 `core:network` / `core:database`，没有独立的适配器契约层。 |
| 合并 `core:navigation-contract` → `core:navigation-runtime` | 不做 | 后者使用完整 `fragmject.android.compose` 插件，合并后 9 个 `feature:*:api` 的编译类路径会多出 Compose 与 lifecycle-viewmodel-compose，规则 16（api 只依赖导航契约）失去意义。 |
| 用 NIA 式约定插件注入 core 依赖 | 不做 | 守卫只采集直接声明的 `ProjectDependency`，注入产生的隐式边不经过白名单，白名单会变成可绕过的文档。 |

> **2026-12-19 勘误**：原表曾记录「`core:pet` 下沉进 `:app` → 不做，理由：下沉后只剩代码评审，属于约束降级」。该评估已推翻：
> R7 明确禁止 `:core:` / `:feature:` 依赖 `:app`（且 `:app` 依赖全部 feature impl，反向边会形成环），
> Konsist 规则 `core and feature do not depend on app` 也检查越界 import，因此下沉后约束并未降级。
> 宠物已并入 `:app` 的 `app/pet` 包（`com.example.fragmject.app.pet`），并删除 `:core:pet` 模块。

---

## 附录：NIA 事实索引（用于复核）

| 事实 | NIA 位置 |
|---|---|
| 模块四分类：`app` / `feature` / `core` / `Miscellaneous modules`（`sync`、`benchmark`、`test` 模块、`app-nia-catalog`） | `docs/ModularizationLearningJourney.md` 的 Module types 一节 |
| 测试模块成对命名与形态 | `core/data-test`、`core/datastore-test`、`core/testing`、`core/screenshot-testing`、`sync/sync-test`、`ui-test-hilt-manifest` |
| 约定插件注入依赖（无白名单守卫） | `build-logic/convention/.../AndroidFeatureImplConventionPlugin.kt`、`AndroidFeatureApiConventionPlugin.kt` |
| 依赖图生成 + CI 新鲜度校验 | `build-logic/convention/.../Graph.kt`；`.github/workflows/Build.yaml`（`graphUpdate` 后比对 diff） |

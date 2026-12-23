# 依赖策略（版本选型 + 模块依赖治理）

> 本文件记录 fragmject 的两类约定：
> 1. **依赖版本选型与升级**（§1–§4），避免「版本冒进」演变为不可控的技术债；
> 2. **模块依赖治理**（§6），约定「何时可以新增模块」「新能力落点在哪」，避免模块数量随业务迭代持续膨胀。

## 1. 当前策略

项目刻意采用**前沿版本**（Bleeding-edge），以第一时间跟进 Android / Kotlin / Compose 生态的新 API：

| 依赖 | 现状 | 说明 |
|---|---|---|
| AGP | 9.5.3 | 高于正式版，使用 Canary/RC 分支 |
| Kotlin | 2.5.0 | 跟随官方最新 |
| KSP | 2.3.11 | 需与 Kotlin 版本对齐 |
| Room3 | 3.0.3 | `androidx.room3` 尚处 alpha，API 演进频繁 |
| Compose BOM | 2026.12.00 | 跟随月度 BOM |

> 版本以 `gradle/libs.versions.toml` 为唯一事实来源；本表只记录选型立场，升级后需同步，
> 出现漂移以 toml 为准。

## 2. 升级原则

1. **KSP 与 Kotlin 必须联动**：KSP 版本与 Kotlin 编译器版本强绑定，升级时先对齐再发布。
2. **Room3 单独 review**：Room3 处于 alpha，每次升级必须人工 review 迁移 API（如 `suspend fun migrate(connection: SQLiteConnection)` 签名变化），并在 CI 中跑通 `schemas/` 的 migration 校验。
3. **AGP 升 Canary 需谨慎**：新 AGP 可能改变默认行为或引入 breaking change，升级后需全量构建验证。
4. **Compose BOM 月度跟进**：BOM 由 Google 统一管理子版本，仅需升级 BOM 版本，禁止单独 pin 子模块版本。

## 3. 自动化（Renovate）

- 配置文件：`.github/renovate.json`
- 默认策略：`rangeStrategy = bump`，每周一自动开 PR。
- 已分组：`Room3 (alpha)`、`AGP`、`Kotlin & KSP`、`Compose BOM`，便于分组 review 与回滚。
- GitHub Actions 一律 pin 到 commit SHA（`.github/workflows/*.yml` 里形如
  `uses: owner/action@<40 位 SHA> # vX.Y.Z`）。tag 可被上游移动，跟 tag 等于放弃
  「CI 跑的是哪份代码」的可复现性；SHA 的升级由 `helpers:pinGitHubActionDigests` 预设维护，
  它会把注释里的版本一起改掉，因此**不要手工把 SHA 改回 tag**。
- Runner 镜像固定为 `ubuntu-24.04`（不用 `ubuntu-latest`）：镜像标签迁移会静默改变
  JDK / KVM / GPU 行为，表现是「代码没动但 CI 变红」。
- **JDK 版本对齐（本地与 CI）**：根目录 `.java-version` 固定为 `25`，CI 使用 Temurin 25，
  本地 Gradle 也须运行在 JDK 25（Android Studio 自带 JBR 25 即可）；字节码目标仍为 JVM 21。
  修改 Java 主版本属于平台行为变更（正则栈深度、detekt 类型解析等）必须同步 CI 与本地，
  并跑全量 CI 工作流验证；不允许「本地能过」但 CI 运行 JDK 不同。
- **OS 差异边界**：本地 macOS 与 CI Ubuntu 的差异保留，Roborazzi 截图基线按
  `src/test/screenshots/macos/` 与 `linux/` 分平台维护，不追求跨 OS 像素一致。

## 4. 升级 checklist

- [ ] `libs.versions.toml` 中版本号与注释同步更新
- [ ] `./gradlew build` 全量构建通过
- [ ] Room3 升级时，核对 `schemas/` 下各版本 json 是否存在、auto-migration 是否有兜底
- [ ] 升级后跑一遍 `:app:compileDebugKotlin` 确认 Hilt KSP 依赖图无误
- [ ] 若涉及 Compose 稳定性，同步更新 `compose_stability_config.conf` 或对应 `@Immutable` 注解

## 5. 架构分层约定（UseCase 边界）

领域层 `core:domain` 同时提供 Repository 接口与 UseCase，二者边界约定如下：

- **UseCase 承担领域校验、聚合或业务编排**：例如 `LoginUseCase` 校验输入，`HomeHeaderAggregateUseCase` 聚合同一 Repository 的 banner + 置顶文章；不以 Repository 数量判断是否需要 UseCase。
- **单 Repository 的单步查询/写入由 ViewModel 直接依赖 Repository 接口**：不再为「一个 UseCase 仅透传调用一个 Repository 方法」的形式性封装新建 UseCase，避免产生大量透传型 UseCase。
- 领域输入校验（如登录的空值/格式校验）归 UseCase；数据持久化副作用归 data 层 Adapter。

> 这是刻意为之的务实分层，不追求 UseCase 全覆盖。

- Repository 的结果类型应覆盖预期网络、业务和持久化失败；协程取消原样传播。分页业务错误必须进入 `LoadResult.Error`，不能伪装成空列表或末页。
- **业务码**：服务端 `errorCode` 的取值只在 `ApiCode`（data-contract）定义，成功与否只经 `HttpResponse.isSuccess` 判断；生产代码禁止对 `errorCode` 做字面量比较（`ArchitectureTest` 规则 18 守卫）。服务端「要求登录」(`-1001`) 只在 `toFailureCode()` 一处映射为领域码 `DomainResult.ERROR_UNAUTHENTICATED`，其余业务码原样透传。
- **结果类型选型**（新增端口按此选，不再新造）：带数据的查询/刷新用 `DomainResult`；无数据写操作（分享、收藏、下载、清缓存）用 `SimpleResult`；登录/注册用 `AuthResult`；媒体保存用 `MediaSaveResult`。网络调用统一经 `fetchAsDomainResult` / `fetchAsSimpleResult`，不在仓库里手写 try/catch；`core:data-repository` 不得使用 `runCatching`（会吞掉协程取消，`ArchitectureTest` 规则 19 守卫），也不得对外暴露 `kotlin.Result`。
- 「失败可降级为无数据」的读取（如用户积分）约定为：失败返回 `null`，由 UI 展示默认值；业务失败即使携带 data 也不视为有效数据。
- `core:domain` 源码不依赖 Android framework 类型，但当前仍使用 Android library 插件，并公开接受 `PagingData` 耦合；不等同于完全技术无关的领域核心。
- `core:model` 是**共享协议模型**的唯一落点；DTO / 领域模型 / UI 模型三套拆分已被 [ADR-0001](adr/0001-shared-protocol-model.md) 定案否决（`core:domain` 只能依赖 `core:model`，拆分必然产生双份同构模型）。重启条件与举证要求见该 ADR §5/§6，**评审中不再重复论证**；试图新增 `*Dto` 会被 `ArchitectureTest` 规则 29 拦截。
- 平台相关 UI 引擎保留在对应 core 模块。WebView 对业务层只提供脚本文本、图片长按等语义能力，不通过公开容器回调暴露原生 WebView。
- 显式退出以本地用户与业务 Cookie 清理完成为成功；远端退出尽力执行。服务端 `-1001` 的全局失效、跨账户状态清理与 Cookie 过期检测尚未统一，不能把本地用户存在等同于服务端会话有效。
- 导航图绑定必须有所有权并在组合退出时释放。登录回跳与详情目标保留至 Activity 配置变更，不承诺进程死亡恢复。
- 登录态为三态（`AuthStatus`：未知/已登录/未登录）。守卫只在**确认未登录**时拦截；未知时暂存受保护目标，待状态确定后再放行或跳转登录。深层链接中的受保护目标同样经 `navigate` 守卫。
- 外部可控输入必须白名单校验：WebView 主动加载仅允许 http(s) 与应用内置 `file:///android_asset/`（`WebViewCommons.isLoadableUrl`），web 深链仅允许 http(s)。网页申请摄像头/麦克风仅限 https 来源，每次弹窗展示来源并由用户确认，且只授予受支持的资源。

## 6. 模块依赖治理（防膨胀）

### 6.1 核心立场

**模块是「边界的强制手段」，不是「分类工具」。**

当某个约束无法用包名/包结构强制、必须在 Gradle 层可执行时，才值得新增模块；仅为「把同一类技术代码放一起」而拆模块，会让 `core` 持续膨胀，且每次新增能力都要重新争论归属。

因此本项目的默认动作是：**用「包」组织，用「契约」隔离，最后才考虑「模块」。**

### 6.2 新增模块门槛（必须满足其一）

| 条件 | 说明 |
|---|---|
| ① 存在**领域边界** | 不同业务上下文、不同变更频率、不同负责人 |
| ② 需要 **Gradle 层可执行的约束** | 如「feature 不得依赖数据实现」，靠包名无法强制 |
| ③ 需要**物理隔离** | 独立发布 / 独立编译 / 动态交付 |

三条都不满足时，**用包组织**（如 `data-repository/media/`、`data-repository/system/`），并靠 §6.5 的既有规则约束方向。

> 反例（本项目已否决）：为「把平台工具类按 UI/数据/基础设施分类」而把 `core:android-platform` 拆成 3 个新模块。该诉求的真实原因是若干业务能力缺契约，而非分类不当。

### 6.3 新能力落点决策树

新增一个能力（尤其是需要 Android 平台 API 的能力）时，按顺序判断：

```
需要 Android platform API / 第三方 SDK API？
├─ 否 → 直接落在领域层（core:domain）或 UI 层（core:ui / feature impl）
└─ 是 → 谁消费？
   ├─ 仅 core 内部（data-repository / network / webview）
   │     → 实现放 core:android-platform，不建契约
   ├─ 被 feature 消费（绝大多数情况）
   │     → 契约（接口 + 模型）放 core:domain
   │       实现放 core:data-repository（或其对应的数据实现模块）
   │       feature 只依赖契约 ★
   └─ 想让 feature 直接调用平台类
         → 禁止。说明缺契约，回到上一条
```

★ **这是本项目的关键约束**：`feature` 不直接依赖 `core:android-platform`。它由 Gradle 守卫白名单 + Konsist 规则 12 双重强制（见 §6.5）。

### 6.4 契约归属：`core:domain`，而非 `feature:*:api`

经决策，本项目**统一将业务能力契约放 `core:domain`**，而非各 feature 自己的 `api` 模块：

| 模块 | 承载内容 |
|---|---|
| `feature:*:api` | **仅对外契约**：`NavKey` 路由键、跨 feature 语义 Navigator |
| `core:domain` | **业务能力端口**：Repository 接口、UseCase、领域结果模型、平台能力契约 |
| `core:data-repository` | 上述端口的实现（Hilt `@Binds` 绑定） |
| `core:database` | **例外**：直接实现 `HistoryRepository` / `ScheduleRepository` / `ThemeRepository` / `OtpAccountRepository` 四个 domain 端口（零逻辑链合并，见 §6.6），其余通过 data-contract 本地端口间接实现 |

理由：

1. 若允许 feature 私有端口放进自己的 `api`，该模块会同时承载「对外路由契约」与「给自己用的内部端口」两种语义，后续无法判断某个端口能否被别的 feature 引用；
2. 「单消费者端口是否该上移」是一个会反复出现的判断题，统一放 `core:domain` 可消除这类判断；
3. `core:domain` 的膨胀是可预期的、可拆分的（见 §6.6），而语义混杂的 `api` 模块难以拆分。

**已落地的例子**：

- `SystemStorage`（`core/domain/system/`）— 缓存目录与清理，实现 `SystemStorageImpl` 在 `core/data-repository/system/`

> 注：原先的 `MediaEditor` / `ImageHandle` / `ImageSource` 端口已随「图片编辑引擎化」重构为 `core:image-editor` 引擎——画布、裁剪、编码、落盘整体收敛进引擎，不再以领域端口形式暴露。这类「平台相关 UI 能力」应走 core 引擎而非 domain 端口，详见 §6.10。

### 6.5 现有约束清单（CI 可执行）

**A. Gradle 依赖守卫** — `build-logic/convention/.../FragmjectAndroidDependencyGuardPlugin.kt`，任务 `./gradlew verifyModuleDependencies`。矩阵与白名单的唯一数据源是 `config/architecture-policy.json`。

| 规则 | 内容 |
|---|---|
| 环检测 | 模块依赖图必须是 DAG |
| app 聚合 | 所有 `feature:*:impl` 必须被 `:app` 依赖 |
| app 白名单 | `appAllowed` 正向声明 |
| R4/R7 | `core` 不得反向依赖 `feature`；core/feature 不得依赖 `:app` |
| R1/R5 | `domain` 不依赖 data/network/database；`data-repository` 不依赖 network/database |
| R2/R3/R6 | feature impl 不依赖其他 feature 的 impl/api；feature api 不依赖 feature impl |
| R8 | feature → core 必须在 `featureAllowedCore` 内（宠物已并入 `:app`，不属于 core 模块） |
| R9 | `feature:*:api` → core 走 `featureApiAllowedCore` 正向声明；`feature:*:impl` → core 走 `featureAllowedCore`（更宽）。契约层不得引入 domain/ui/runtime 等机制模块 |
| R10 | `feature:*:api` 不得依赖其他 `feature:*:api`（契约层禁横向边；补 Gradle R2/R3 与 Konsist 规则 3 的交叉盲区） |
| core→core 矩阵 | `coreBase` ∪ `coreExceptions` 正向声明，未登记即失败；例外理由见 §6.6 |

#### 依赖矩阵（生成）

<!-- BEGIN:GENERATED dependency-matrix -->
> 本区段由 `config/architecture-policy.json` 生成，**请勿手工编辑**；修改后运行 `./gradlew updateArchitectureDocs`。

**`:app` 允许依赖（`appAllowed`）**

| 分组 | 模块 |
|---|---|
| core 聚合（`appAggregates`） | `:core:data-repository`、`:core:database`、`:core:designsystem`、`:core:domain`、`:core:navigation-contract`、`:core:navigation-runtime`、`:core:network` |
| core 能力型（§6.6 登记） | `:core:diagnostics`、`:core:webview` |
| feature impl | `:feature:article:impl`、`:feature:auth:impl`、`:feature:calendar:impl`、`:feature:collection:impl`、`:feature:demo:impl`、`:feature:diagnostics:impl`、`:feature:home:impl`、`:feature:otp:impl`、`:feature:picture:impl`、`:feature:search:impl`、`:feature:user:impl` |
| feature api | `:feature:article:api`、`:feature:auth:api`、`:feature:calendar:api`、`:feature:collection:api`、`:feature:demo:api`、`:feature:diagnostics:api`、`:feature:home:api`、`:feature:otp:api`、`:feature:picture:api`、`:feature:search:api`、`:feature:user:api` |
| 其他 | `:security` |

**`feature:*:impl` → `core:*` 白名单（`featureAllowedCore`）**

`:core:designsystem`、`:core:domain`、`:core:image-editor`、`:core:model`、`:core:navigation-contract`、`:core:navigation-runtime`、`:core:ui`、`:core:webview`

**`feature:*:api` → `core:*` 白名单（`featureApiAllowedCore`）**

`:core:navigation-contract`

**`core:*` → `core:*` 允许矩阵（`coreBase` ∪ `coreExceptions`）**

| 模块 | 允许依赖的 core 模块 | 备注 |
|---|---|---|
| `:core:android-platform` | — | — |
| `:core:data-contract` | `:core:model` | — |
| `:core:data-repository` | `:core:android-platform`、`:core:data-contract`、`:core:diagnostics`、`:core:domain`、`:core:model` | — |
| `:core:database` | `:core:android-platform`、`:core:data-contract`、`:core:domain`（登记例外）、`:core:model` | 含 1 条登记例外，见 §6.6 |
| `:core:designsystem` | — | — |
| `:core:diagnostics` | — | — |
| `:core:domain` | `:core:model` | — |
| `:core:image-editor` | `:core:android-platform`、`:core:domain` | — |
| `:core:model` | — | — |
| `:core:navigation-contract` | — | — |
| `:core:navigation-runtime` | — | — |
| `:core:network` | `:core:android-platform`、`:core:data-contract`、`:core:domain`（登记例外）、`:core:model` | 含 1 条登记例外，见 §6.6 |
| `:core:testing` | `:core:domain`（登记例外） | 含 1 条登记例外，见 §6.6 |
| `:core:ui` | `:core:designsystem`、`:core:domain`（登记例外）、`:core:model`（登记例外） | 含 2 条登记例外，见 §6.6 |
| `:core:webview` | `:core:android-platform`、`:core:domain` | — |

**`:app` 聚合白名单（`appAggregates`，上限 7 条）**

`:core:data-repository`、`:core:database`、`:core:designsystem`、`:core:domain`、`:core:navigation-contract`、`:core:navigation-runtime`、`:core:network`
<!-- END:GENERATED dependency-matrix -->

**组合根必须显式声明契约层**：`feature:*:impl` 对自身 api 一律用 `implementation(...)`，**不得用 `api(...)`**；
`:app` 需要 NavKey 装配导航图，因此同时声明 9 条 `implementation(project(":feature:x:api"))`，
两类边都在 `appAllowed` 内。原因：Gradle 守卫的依赖边采集（`declaredProjectDependencies`）只收集**直接** `ProjectDependency`，
若 impl 用 `api()` 把契约层传递给 app，白名单对 api 层就形同虚设——app 不声明也能编译，删掉声明也不会被发现。
降级后「少声明一条即编译失败」，白名单才真正生效。

**B. 源码与 API 回归规则** — `app/src/test/.../architecture/`（按主题拆分为 `ArchitectureLayeringTest` / `ArchitecturePlatformApiTest` / `ArchitectureUiContractTest` / `ArchitectureModelTest` / `ArchitectureGuardTest`，共享逻辑在 `ArchitectureSupport`），含 Konsist import 检查、公开 WebView 容器参数检查与选择器守卫
运行：`./gradlew :app:testDebugUnitTest --tests "*Architecture*"`

规则 1–7（分层方向）、8–11（Android framework 白名单/黑名单）、**12（feature 不得依赖数据平台与数据实现）**、**13（`android.webkit.*` 仅限 `core:webview`）**、**14（feature 内必须使用 `hiltViewModel()`）**、**15（`CookieStore` 实现仅限 `core:webview`）**、16（feature api 仅依赖导航契约）、17（database 领域端口例外白名单）、**18/19（业务成功码与 `runCatching`）**、**20（导航契约完整接入：方法禁止默认实现 + `Navigators` 字段/`noop()`/app 实现必须齐全）**、**21（`:app` 不得引用数据实现层，白名单登记制）**、**22（`core:designsystem` 不得 import 任何项目内模块，只放颜色/间距/主题）**、**23（UI 层 `core:ui` / `app/pet` 不得下探 data/network/database）**、**24（`feature:*:impl` 不得硬编码 `Color(0x...)`，见 §6.7）**、**31（`coreExceptions` 与 §6.6 双向一致）**、**31b（`app` → `core:*` 的能力型边必须在 §6.6 登记，聚合边除外）**、**34（CameraX / ML Kit 仅限 `feature:authenticator:impl` 的 `scanner` 子包）**、**35（分层守卫同样覆盖不写 import、直接用全限定名的跨文件引用）**，以及公开 WebView 容器参数回归检查与 `boundary selectors match real files`（防止选择器写错导致规则空转）。规则 31 / 31b 从单一数据源 `config/architecture-policy.json` 读取矩阵，不再解析守卫源码文本。

> Gradle 守卫与 Konsist 互补：`implementation(project(...))` 不产生 import 时 Konsist 感知不到；反之 Gradle 看不到源码内的越界引用。二者必须同时维护。

### 6.6 例外管理

例外不是「开了就不管」，必须**限定到具体模块 + 写明理由 + 同步配置**。
依赖矩阵例外（core→core 例外边、app 能力型 core 边）统一登记在单一数据源 `config/architecture-policy.json`
（`coreExceptions` / `appCapabilityReasons`），下表由 `./gradlew updateArchitectureDocs` 生成，
架构测试规则 31 / 31b 与 `checkArchitectureDocs` 校验其与配置双向一致。

#### 依赖矩阵例外（生成）

<!-- BEGIN:GENERATED dependency-exceptions -->
> 本区段由 `config/architecture-policy.json` 生成，**请勿手工编辑**；修改后运行 `./gradlew updateArchitectureDocs`。

| 例外 | 位置 | 理由 |
|---|---|---|
| `core:database` 依赖 `core:domain` | `config/architecture-policy.json` `coreExceptions` | database 直接实现 domain 端口（History/Schedule/Theme/OtpAccount 均无中间透传层），domain 为纯契约层，数据实现依赖领域抽象方向正确 |
| `core:network` 依赖 `core:domain` | `config/architecture-policy.json` `coreExceptions` | network 依赖 domain 仅为引用 CookieStore 共享会话契约（WebView 登录后由 OkHttp 复用）；实现唯一在 core:webview（经 Hilt @Binds 绑定），network 只注入使用，规则 15 在源码层二次拦截 network 内出现 CookieStore 实现类 |
| `core:testing` 依赖 `core:domain` | `config/architecture-policy.json` `coreExceptions` | 共享认证测试 fake 需要领域端口类型（AuthGateway / UserRepository / CookieStore）；只被 testImplementation 消费，不进生产包 |
| `core:ui` 依赖 `core:domain` | `config/architecture-policy.json` `coreExceptions` | CollectInteraction 引用 domain 的 CollectState 契约；业务文案/图标必须参数化可覆盖（ArticleFeedLabels / FeedCard），不得下探 data-repository / network / database |
| `core:ui` 依赖 `core:model` | `config/architecture-policy.json` `coreExceptions` | ArticleFeedMapper 展示领域模型；只允许这一条例外边，不得下探 data-repository / network / database |
| `app` → `core:diagnostics` | `config/architecture-policy.json` `appCapabilityReasons` | 组合根在 Application.attachBaseContext 早期安装崩溃处理器并延后触发本地维护；不走 Hilt 聚合，故不放入 appAggregates 白名单 |
| `app` → `core:webview` | `config/architecture-policy.json` `appCapabilityReasons` | 组合根在 Application.onCreate 调用一次 webViewPool.install(debuggable) 完成装配（调试开关、预热、onTrimMemory/onLowMemory 回收由池内自管）；install() 是直接调用能力而非 Hilt 装配，故不放入 appAggregates 白名单 |
<!-- END:GENERATED dependency-exceptions -->

#### 其它治理例外（手工维护）

| 例外 | 位置 | 理由 |
|---|---|---|
| Konsist 规则 13 放行 `feature/demo/impl` | 规则内 `filterNot` | demo 是平台 API 演示模块，业务 feature 不得效仿 |
| `:app` 组合根使用 lifecycle 的 `viewModel()` | 规则 14 仅过滤 `/feature/` | `AppNavViewModel` 在 `NavDisplay` 之外，本就应是 Activity 作用域 |
| 大屏 DetailPane 用 `ProvideDetailPaneViewModelStore` 自建 owner | `core:navigation-runtime` | DetailPane 不在 `NavEntry` 内，拿不到 entry 级 store，需按 key 提供等价作用域 |
| `CookieStore` 实现放 `core:webview`，由 `:app` 聚合注入 | `config/architecture-policy.json` + Konsist 规则 15 | network 不得依赖 webview；实现必须经 Hilt 绑定，network 只允许注入使用 |
| 扫码实现并入 `feature:authenticator:impl` 的 `scanner` 子包（2026-12 由 `core:qrscanner` 删除迁入） | `settings.gradle.kts` + `config/architecture-policy.json` + 规则 34 选择器 | 扫码唯一消费方是认证器，demo 扫码示例已于 2026-12 移除、无跨 feature 复用方；按用户决策认定其属于认证器业务 UI，是对 §6.10「不得以单消费者下沉」的显式例外。CameraX / ML Kit 独占由规则 34 收窄到 `scanner` 子包强制；若未来出现第二个 feature 需要扫码，必须重新抽回 core 引擎 |
| `:app` 的 `FragmjectApplication` import `core.network.di.NoCacheOkHttpClient` | 规则 21 白名单 `appDataImportAllowlist`（`config/architecture-policy.json`） | Coil 需要无磁盘缓存 OkHttpClient 的 qualifier（与下载共用同一实例）。彻底消除需把 ImageLoader 装配下沉到同时可见 coil 与 network 的 core 模块，属独立重构 |
| `:benchmark` 不参与 Gradle 依赖方向校验 | 守卫 `TEST_ONLY_MODULES` | `com.android.test` 模块经 `baselineProfile` 配置被 `:app` 驱动，又经 `targetProjectPath` 反向持有 `:app` 的 testedApk，这条边既非运行期依赖，也会被环检测误判成 `:app ↔ :benchmark`。测试模块不产出生产代码，方向校验对其无意义 |

新增例外时同步改 `config/architecture-policy.json` 与 Konsist 规则，运行 `./gradlew updateArchitectureDocs` 生成本节表格并在 PR 说明；**任何例外都应能回答「为什么不用契约」。**

### 6.7 `core:designsystem` 与 `core:ui` 的边界

| | `core:designsystem` | `core:ui` |
|---|---|---|
| 定位 | 设计令牌 + 主题 | 通用 Compose 组件（含业务 UI 映射，登记例外） |
| 允许内容 | `AppColors` / `AppTheme` / `LocalWindowSizeClass` | `components/` / `mapper/` / `utils/` |
| 禁止 | import 任何项目内模块；出现 Composable 组件 | 下探 `data-repository` / `network` / `database` |
| 允许依赖 | 仅第三方（Compose / Material3） | `designsystem` + 例外 `model` / `domain` |

漂浮宠物位于 `:app` 的 `app/pet` 包（2026-12 由 `:core:pet` 并入）：遵守与 `core:ui` 相同的禁止项
（不下探数据层、色值入 `AppColors`），只被组合根挂载；feature / core 不得依赖 `:app`（R7），
因此其他模块无法使用宠物。`isUiLayerFile()` 匹配 `/app/pet/` 以保留规则 11 / 23 覆盖。

约定：

- **新增色值一律进 `AppColors`**，组件内不许再出现 `Color(0xFF...)`；间距/圆角不做全局令牌，组件内就地使用 dp；
  已收敛的骨架屏色、下拉刷新底色与提示文字色见 `AppColors.skeleton* / refresh*`，
  图片选择器与预览的色值见 `AppColors.menuContainer / mediaPlaceholder`（原为 `feature/picture/impl` 内硬编码）。
  该约定**有机器守卫**：Konsist 规则 24 禁止 `feature:*:impl` 出现 `Color(0x...)`，
  仅放行 `*Colors.kt` / `*Theme.kt`（颜色定义处）与 `/feature/demo/`（演示模块）。
- **组件一律进 `core:ui`**（`TitleBar` / `BackIcon` / `BottomNavItem` / `NightSwitchButton` 已从
  designsystem 迁入）。
- **业务语义必须参数化**：文案走 `ArticleFeedLabels`，图标走 `FeedCard` 的
  `toggleCheckedIconRes` / `toggleUncheckedIconRes`；默认值只为兼容现有调用方，不代表固定语义。
- **业务资源不进 core:ui**：`ic_web_*` / `ic_bottom_bar_*` / `ic_browser` / `ic_rank` 等已下放到
  各自 feature；core:ui 只保留组件自用的 `empty` / `ic_right` / `refreshing_*` / `avatar_*`，
  以及作为 FeedCard 默认值的中性 `ic_toggle_*`。

### 6.8 `core:domain` 的拆分触发条件

`core:domain` 是当前唯一承载全部领域契约的模块，业务增长时它才是真正会膨胀的地方（当前 34 个 main kt 文件）。

**现在不拆**，用 `repository/` `usecase/` `media/` `system/` `result/` 等包组织即可。文件数量只作为评审信号，不作为自动拆分阈值。考虑拆分时，应有以下证据：

- 明显独立的业务上下文具有不同负责人、变更频率或发布需求；
- 无关业务变更持续造成跨上下文修改、编译或测试影响；
- 新模块能建立明确且可执行的依赖边界，而不是仅增加分类目录。

满足 §6.2 门槛后，可按限界上下文拆分：

```
core:domain → domain:content   （文章 / 收藏 / 搜索 / 积分）
              domain:identity  （登录注册 / 会话）
              domain:media     （媒体与相册 / 图片编辑）
              domain:system    （主题 / 缓存 / 存储）
```

### 6.9 `core:android-platform` 的定位

它是**零依赖的叶子模块**，承载「多方共用的 Android 平台原语」。消费方**只限 core 内部**
（`database` / `data-repository` / `image-editor` / `network` / `webview`）；`app` 与 `feature`
一律经 `core:domain` 端口间接使用，不得直接依赖（守卫白名单未声明即失败）。

职责用**包**划分，不按技术类别再拆模块（否则违反 §6.2 门槛）。下表「典型消费方」为示例，
实际以各模块 `build.gradle.kts` 的依赖声明为准：

| 包 | 内容 | 典型消费方 |
|---|---|---|
| `media/` | `MediaStoreUtils`、`MediaRow`、`BitmapCodec`、`BitmapDecoder`、`UriPathUtils` | data-repository |
| `file/` | `FileUtils` 门面及其 internal 实现（`FileIOUtils`/`FileSizeUtils`/`FileMimeUtils`） | network、data-repository |
| `cache/` | `CacheUtils`、`CacheDirs` | network、webview、data-repository |
| `digest/` | `DigestUtils` | webview |
| `app/` | `AppCoroutineScope`（进程级协程作用域，Hilt 单例） | data-repository、webview |

**跨模块的隐式契约必须集中定义**：缓存目录名由 `CacheDirs` 统一声明，
`core:network`（`OKHTTP`）、`core:webview`（`WEB`/`WEB_HTML`）、
`app`（`COIL`）与 `SystemStorage` 的清理排除表（`PROTECTED`）全部引用同一常量。
分散硬编码时，任一侧改名不报错但会**删掉正在使用的缓存**。

### 6.10 core 引擎模块（`webview` / `image-editor`）

这两个模块是一类**独立于「共享复用」逻辑之外的落点**，与 `core:ui` / `core:designsystem` 等「通用库」不同：

| 模块 | 持有的平台能力 / 第三方 SDK |
|---|---|
| `core:webview` | `android.webkit.*` 门面 + 池化 + CookieStore |
| `core:image-editor` | 位图解码（`android-platform`）+ Canvas 自绘编辑 |

> 曾有的 `core:player`（media3 / ExoPlayer）已于 2026-10 移除：播放能力随「视频播放」示例页一并下线，
> 该能力不再有承载场景，保留一个无消费者的引擎模块只会增加维护面。

**准入条件**（满足其一，且需被 feature 直接调用；否则按 §6.3 走「domain 端口 + data 实现」路径）：

> 漂浮宠物（现位于 `:app` 的 `app/pet` 包）**不属于**本类别：引擎模块要求「被 feature 直接调用」，而宠物恰恰**禁止** feature 使用
> （全局装饰层只能由组合根挂一次），也不持有平台 API / 第三方 SDK。它的成模块依据是 §6.2 条件②。

1. 需要 Android platform API 或第三方 SDK API，**且该能力以 UI 形态存在**（画布、相机等），无法用 domain 端口表达；
2. 该能力若做成 domain 端口，会导致端口签名里出现平台类型（历史上 `MediaEditor` / `ImageHandle` / `ImageSource` 三个端口正是因此被 `core:image-editor` 取代，见 §6.4 注）。

**明确排除一条误判**：**不得以「当前只有 1 个消费者」为由把引擎模块下沉回 feature。**
引擎化的目的是消灭平台类型泄漏与 domain 端口污染，不是共享复用；消费者数量是结果，不是判据。
（`core:image-editor` 当前仅 `feature/picture/impl` 消费，属预期；扫码是 2026-12 的显式例外，见 §6.10 上表与 §6.6 例外表。）

约束：

- 引擎可依赖 `core:domain`（如 `image-editor` 用 `MediaRepository` 落盘）与 `core:android-platform`，但**不得反向依赖 feature**；
- feature 依赖引擎必须走 `featureAllowedCore` 白名单（已含上述两个）；
- 引擎内部的业务语义（如图片保存结果）只表达「引擎输出」，不含具体业务规则；
- 2026-12 起扫码实现已并入 `feature:authenticator:impl` 的 `scanner` 子包（`core:qrscanner` 删除）：
  相机权限与扫描会话仍收敛在 `QrScannerSession`（`rememberQrScannerSession`），永久拒绝判定、
  设置页跳转、`restart()` 都在其中；CameraX / ML Kit 的独占由 Konsist 规则 34 收窄到
  `.../feature/authenticator/scanner/` 路径强制，认证器其余代码与其它 feature 不得直接引入；
- 2026-12 起 `image-editor` 的会话编排收敛到 `ImageEditorSession`（唯一入口）：保存、裁剪合成、
  贴纸解码、释放时机都在引擎内，`feature/picture/impl` 只保留产品外壳；`ImageSaveCoordinator` 收为 `internal`。

> `core:diagnostics` **不属于引擎模块**：它是无 Hilt / 无网络 / 无 Room 的进程级诊断能力（崩溃捕获、系统退出补盲、脱敏落盘），
> 由 `:app` 在 `attachBaseContext` 早期直接装配（经 `appCapabilityReasons` 登记），`core:data-repository` 承载 `DiagnosticsRepository` 实现；
> 详见 [`crash-observability.md`](./crash-observability.md)。

### 6.11 变更 checklist

新增能力或模块时逐项确认：

- [ ] 是否真的需要新模块？（对照 §6.2 三条门槛；平台 UI 能力另见 §6.10 引擎类别）
- [ ] 若 feature 需要该能力：契约是否在 `core:domain`、实现是否在 `core:data-repository`？
- [ ] 是否引入了 `feature → core:android-platform` 边？（应为否）
- [ ] 新增的 `android.*` 导入是否落在规则 9/10/11 的白名单内？
- [ ] 是否已在 `config/architecture-policy.json` 登记模块 / 依赖边，并运行 `./gradlew updateArchitectureDocs` 同步生成文档？
- [ ] 新模块是否在 `config/coverage-gates.json` 登记覆盖率门槛？
- [ ] 若新增例外：是否在配置中写 `reason` 并生成 §6.6 登记行？
- [ ] `./gradlew verifyModuleDependencies`、`checkArchitectureDocs` 与 `--tests "*Architecture*"` 均通过
- [ ] **反向验证**：故意构造一处违规，确认对应规则确实 fail（证明非空转）

## 7. 第三方许可清单

随 APK 分发与仅构建期使用的第三方组件、版本与许可证，统一登记在
[`third-party-licenses.md`](./third-party-licenses.md)。约定：

- 新增**运行时**依赖（`implementation` / `api`）时，同一 PR 内登记该表；仅构建与测试的依赖
  也要登记，但标注为「不进产物」。
- 表中「许可证」列写 SPDX 标识；闭源 SDK 写明适用条款（如 Google ML Kit Terms），
  不得含糊为「开源」。
- 该表是合规台账，CI 目前**没有**自动校验（未接 license-report 任务），因此靠 PR 评审兜底。

# 分层架构指南

本文档是「**新增代码该放哪里**」的第一入口：模块分层、各层职责、依赖方向、feature 内部目录约定，以及机器可执行的约束清单。

导航（NavKey / Navigator 契约）的专门说明见 [navigation.md](./navigation.md)。
依赖策略与例外管理的完整论述见 [`dependencies-policy.md`](./dependencies-policy.md)。

## 一、全景：一个组合根 + 三层 core + 两层 feature

```
        ┌──────────────────────────────────────────┐
        │  :app   组合根：Hilt 聚合 + 导航映射       │
        └───────────────┬──────────────────────────┘
                        │ 依赖所有 feature:impl
        ┌───────────────┴──────────────────────────┐
        │  feature:{name}:api   对外契约（仅 NavKey）│  ← 跨域跳转只经它
        │  feature:{name}:impl  页面 / ViewModel     │
        └───────────────┬──────────────────────────┘
                        │ 依赖 core（白名单内）
        ┌───────────────┴──────────────────────────┐
        │  core:*   共享能力（按职责再分层，见下表）  │
        └───────────────┬──────────────────────────┘
                        │
        ┌───────────────┴──────────────────────────┐
        │  core:android-platform + 第三方 SDK        │  ← 仅 core 内部可见
        └──────────────────────────────────────────┘
```

> 全量模块依赖图见 [graphs/dependencies.md](./graphs/dependencies.md)——由 `./gradlew graphUpdate` 生成，
> CI 会校验其与代码是否一致；上面的分层图只表达方向，不含具体边。

### core 模块按职责分组

| 类别           | 模块                            | 职责                                                                                                                                      |
|----------------|---------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------|
| **数据模型**   | `core:model`                    | 跨模块共享的纯数据类（零依赖叶子）                                                                                                        |
| **领域契约**   | `core:domain`                   | Repository 端口、UseCase、领域结果模型、平台能力契约                                                                                      |
| **数据契约**   | `core:data-contract`            | **适配器侧**端口（Remote/Local DataSource）+ HTTP 响应模型                                                                                |
| **数据实现**   | `core:data-repository`          | 领域端口的实现（Hilt `@Binds`）                                                                                                           |
|                | `core:database`                 | KV + Room；**登记例外**：直接实现 4 个 domain 端口                                                                                        |
|                | `core:network`                  | OkHttp + Retrofit；`CookieStore` 只注入不实现                                                                                             |
| **平台能力**   | `core:android-platform`         | Android 原语（零依赖叶子，**仅 core 内部消费**）                                                                                          |
| **可观测性**   | `core:diagnostics`              | 进程级崩溃诊断（崩溃捕获 / 系统退出补盲 / 脱敏落盘；无 Hilt、无网络、无 Room；详见 [`crash-observability.md`](./crash-observability.md)） |
| **引擎模块**   | `core:webview` / `image-editor` | 平台 UI 能力（详见 §四；扫码已于 2026-12 并入 `feature:otp:impl`）                                                                        |
| **导航**       | `core:navigation-contract`      | NavKey 标记、语义 Navigator 接口（纯契约）                                                                                                |
|                | `core:navigation-runtime`       | 注册机制、DetailPane 渲染、ViewModelStore                                                                                                 |
| **设计系统**   | `core:designsystem`             | 颜色 / 间距 / 主题（**不含组件**）                                                                                                        |
| **通用 UI**    | `core:ui`                       | 通用 Compose 组件（含业务 UI 映射，登记例外）                                                                                             |
| **全局装饰层** | `app/pet`（`:app` 内包）        | 漂浮宠物（跨全部页面的绘制层，**仅组合根挂载，feature 不得使用**；2026-12 由 `:core:pet` 并入 `:app`）                                    |
| **测试工具**   | `core:testing`                  | 共享测试 fake 与 JUnit 规则（仅 `testImplementation` 消费，不进生产包）                                                                   |

> 各模块允许依赖的 core 模块由 `config/architecture-policy.json` 统一声明，下表为生成结果（完整矩阵与规则清单见 [`dependencies-policy.md`](./dependencies-policy.md) §6.5）：

<!-- BEGIN:GENERATED dependency-matrix -->
> 本区段由 `config/architecture-policy.json` 生成，**请勿手工编辑**；修改后运行 `./gradlew updateArchitectureDocs`。

**`:app` 允许依赖（`appAllowed`）**

| 分组                         | 模块                                                                                                                                                                                                                                                                     |
|------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| core 聚合（`appAggregates`） | `:core:data-repository`、`:core:database`、`:core:designsystem`、`:core:domain`、`:core:navigation-contract`、`:core:navigation-runtime`、`:core:network`                                                                                                                |
| core 能力型（§6.6 登记）     | `:core:diagnostics`、`:core:webview`                                                                                                                                                                                                                                     |
| feature impl                 | `:feature:article:impl`、`:feature:auth:impl`、`:feature:calendar:impl`、`:feature:collection:impl`、`:feature:demo:impl`、`:feature:diagnostics:impl`、`:feature:home:impl`、`:feature:otp:impl`、`:feature:picture:impl`、`:feature:search:impl`、`:feature:user:impl` |
| feature api                  | `:feature:article:api`、`:feature:auth:api`、`:feature:calendar:api`、`:feature:collection:api`、`:feature:demo:api`、`:feature:diagnostics:api`、`:feature:home:api`、`:feature:otp:api`、`:feature:picture:api`、`:feature:search:api`、`:feature:user:api`            |
| 其他                         | `:security`                                                                                                                                                                                                                                                              |

**`feature:*:impl` → `core:*` 白名单（`featureAllowedCore`）**

`:core:designsystem`、`:core:domain`、`:core:image-editor`、`:core:model`、`:core:navigation-contract`、`:core:navigation-runtime`、`:core:ui`、`:core:webview`

**`feature:*:api` → `core:*` 白名单（`featureApiAllowedCore`）**

`:core:navigation-contract`

**`core:*` → `core:*` 允许矩阵（`coreBase` ∪ `coreExceptions`）**

| 模块                        | 允许依赖的 core 模块                                                                                | 备注                     |
|-----------------------------|-----------------------------------------------------------------------------------------------------|--------------------------|
| `:core:android-platform`    | —                                                                                                   | —                        |
| `:core:data-contract`       | `:core:model`                                                                                       | —                        |
| `:core:data-repository`     | `:core:android-platform`、`:core:data-contract`、`:core:diagnostics`、`:core:domain`、`:core:model` | —                        |
| `:core:database`            | `:core:android-platform`、`:core:data-contract`、`:core:domain`（登记例外）、`:core:model`          | 含 1 条登记例外，见 §6.6 |
| `:core:designsystem`        | —                                                                                                   | —                        |
| `:core:diagnostics`         | —                                                                                                   | —                        |
| `:core:domain`              | `:core:model`                                                                                       | —                        |
| `:core:image-editor`        | `:core:android-platform`、`:core:domain`                                                            | —                        |
| `:core:model`               | —                                                                                                   | —                        |
| `:core:navigation-contract` | —                                                                                                   | —                        |
| `:core:navigation-runtime`  | —                                                                                                   | —                        |
| `:core:network`             | `:core:android-platform`、`:core:data-contract`、`:core:domain`（登记例外）、`:core:model`          | 含 1 条登记例外，见 §6.6 |
| `:core:testing`             | `:core:domain`（登记例外）                                                                          | 含 1 条登记例外，见 §6.6 |
| `:core:ui`                  | `:core:designsystem`、`:core:domain`（登记例外）、`:core:model`（登记例外）                         | 含 2 条登记例外，见 §6.6 |
| `:core:webview`             | `:core:android-platform`、`:core:domain`                                                            | —                        |

**`:app` 聚合白名单（`appAggregates`，上限 7 条）**

`:core:data-repository`、`:core:database`、`:core:designsystem`、`:core:domain`、`:core:navigation-contract`、`:core:navigation-runtime`、`:core:network`
<!-- END:GENERATED dependency-matrix -->

> `core:ui` 的依赖边一共三条：`designsystem` 属**常规边**，`model` / `domain` 两条属**登记例外**（`coreExceptions`，见 `dependencies-policy.md` §6.6）——`ArticleFeedMapper`、`CollectInteraction` 需要这两个零 Android 依赖的契约层（此前仅依赖 designsystem 时，4 个 feature 各复制了一份映射）。业务文案/图标必须参数化可覆盖，且不得下探 data/network/database（规则 23）。
>
> 公开签名白名单：`core:ui` 对外暴露的类型只允许是 `Article`/`Banner` 等 model、`*State` 与 `DomainResult` 一类结果类型；**不得**把 `repository` / `usecase` 类型带进组件签名（新增导出类型需在此登记）。宠物（`app/pet`）的公开入口登记见 §四。 通用容器/叶子组件 `TitleScaffold`、`PagingContentBox`、`PillChipFlow`、`PillChipButton` 及 `EmptyContent` 的扩展参数只接收 UI 参数（`String`/`Modifier`/`Composable` lambda/`TextUnit`），不暴露数据或领域类型。
>
> **模型分层已定案**：`core:model` 是共享协议模型唯一落点，不拆 DTO / 领域模型 / UI 模型（UI 侧只保留 `FeedCardUIState` 这一层）。依据、被否决方案与重启触发条件见 [ADR-0001](./adr/0001-shared-protocol-model.md)；守卫为 `ArchitectureTest` 规则 29，评审不再重复论证。

### 认证链路的分层落点（2026-10 调整）

原先 `UserRepositoryImpl` 一处 165 行，同时承担 transport、Cookie 快照/回滚、落库与登出策略，
业务编排埋在数据层、只能带 Room + CookieStore 一起测。现拆成三段，每段只做一件事：

| 角色                     | 落点                                                             | 职责                                                                                                                              |
|--------------------------|------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------|
| `AuthGateway`            | `core:domain` 端口 / `core:data-repository` 的 `AuthGatewayImpl` | 发请求 + 把 `DataResponse` 翻译成 `AuthExchange`；不写库、不清 Cookie、不持锁                                                     |
| `AuthSessionCoordinator` | `core:domain/usecase`                                            | Cookie 快照/回滚、落库时机、登出异常优先级、会话残留缓存清理（`SessionCacheCleaner`，必须在撤 Cookie 之后）（会话不变量都在这里） |
| `UserRepository`         | `core:domain` 端口 / `UserRepositoryImpl`                        | 仅 observe / save / clear 三个存储原子操作                                                                                        |

判断新代码归属：出现「失败要回滚」「写完要清理」「先后顺序有讲究」→ 属于 `usecase`；
只是读写一个数据源 → 留在 Repository。

## 二、依赖方向（谁能依赖谁）

| 从 → 到                                          | 是否允许                                                                  | 强制方式                 |
|--------------------------------------------------|---------------------------------------------------------------------------|--------------------------|
| `:app` → `feature:*:impl` / `core:*`             | 白名单内允许（`appAllowed`）                                              | Gradle R-聚合            |
| `:app` → `core:android-platform`                 | ❌ 禁止（平台能力须经 domain 端口）                                       | 白名单未声明             |
| `:app` → `:security`                             | ✅ 允许（顶层运行期安全库，独立交付；不经 core 层）                       | `appAllowed`             |
| `:app` → `:benchmark`                            | ✅ 仅 `baselineProfile` 配置，不进入运行时 classpath                      | Gradle `baselineProfile` |
| `feature:*:impl` → `feature:*:impl` / 其他 `api` | ❌ 禁止                                                                   | Gradle R2/R3 + 规则 3/4  |
| `feature:*:api` → `feature:*:impl` / 其他 `api`  | ❌ 禁止                                                                   | Gradle R6/R10            |
| `feature:*:api` → `core:*`                       | 仅 `core:navigation-contract`                                             | Gradle R9 + 规则 16      |
| `feature:*:impl` → `core:*`                      | 白名单内（见上方生成矩阵，不含任何数据实现模块）                          | Gradle R8                |
| `feature:*` / `core:*` → `app/pet` 包            | ❌ 禁止（随 core/feature 不得依赖 `:app` 一并强制；宠物只能由组合根挂载） | Gradle R7 + 规则 5/8     |
| `core:*` → `feature:*` / `:app`                  | ❌ 禁止                                                                   | Gradle R4/R7 + 规则 5/8  |
| `core:domain` → 任何数据模块                     | ❌ 禁止                                                                   | Gradle R1 + 规则 1       |
| `core:*` → `core:*`                              | 正向矩阵 `coreBase ∪ coreExceptions`（见上方生成矩阵），未声明即失败      | Gradle R-core            |

**关键的禁止组合（源码层二次拦截）**：feature 不得 import 数据实现层 / `core:android-platform`（规则 12）；
`android.webkit.*` 仅限 `core:webview`（规则 13）；`:app` 不得引用数据实现层（规则 21，白名单登记制）。

## 三、feature 模块内部结构

```
feature/{name}/api/.../          只放 NavKey（@Serializable），无 Compose / 无 Hilt / 无工具类
feature/{name}/impl/.../
  ui/<功能>/    Screen + ViewModel（页面级，按功能分子目录）
  components/   本 feature 内**被多处复用**的组件
  model/        跨 ui/<功能>/ 与 components/ 共用的 UI 模型与状态
                （个别 feature 用 state/ 命名，二选一即可，不要两个都建）
  nav/          NavContentContributor 注册
  di/           Hilt 模块（@IntoSet 贡献导航注册等）
  assets/       本地 HTML / JS 等资源
  utils/        工具（**复数**；只允许本 feature 使用）
```

### 归属决策树

```
一个 Composable 放哪？
├─ 只有 1 处使用 → 就近放 ui/<功能>/（与使用者同目录）
└─ 被多处使用 → 被谁用？
   ├─ 只被 components/ 用     → components/
   ├─ 被 ui/<功能>/ 和 components/ 都用 → model/? 不：Composable 放 components/
   └─ 被多个 ui/<功能>/ 用     → components/

一个数据类 / 状态类放哪？
├─ 只被一个 Screen 用 → 该文件内 private
├─ 被 ui/X 与 ui/Y 共用 → model/
└─ 被 ui/ 与 components/ 共用 → model/（**不要**挂在任一方，否则产生反向依赖）
```

### 三条反模式

1. **`components/` 反向 import `ui/<功能>/`** —— 共享层依赖叶子层，形成包级循环。被发现过两次（`AccountCard`→`ui.list.OtpCodeItem`、`ScanFrameOverlay`→`ui.add.ScanState`），解法是抽 `model/` 中立包。
2. **UI 模型寄生在 ViewModel 源文件里** —— 一旦组件要用，就会让组件依赖 `ui/<功能>/`。UI 模型一律独立文件放 `model/`。
3. **「只有 1 处使用」就往 `components/` 塞** —— 要看消费者在哪：消费者在 `components/` 内，就该留在 `components/`；消费者是页面，就该放 `ui/<功能>/`。

## 四、core 模块的准入与归属

新增模块前先过 `dependencies-policy.md` §6.2 的三条门槛（领域边界 / Gradle 可执行约束 / 物理隔离）；
不满足就用**包**组织，不要建模块。

### 引擎模块是一类特殊落点

`core:webview`、`core:image-editor` 属于**引擎模块**：它们持有 Android platform API 或第三方 SDK，且**以 UI 形态存在**，无法用 domain 端口表达（历史上 `MediaEditor` / `ImageHandle` / `ImageSource` 三个端口正是因签名里出现平台类型而被 `core:image-editor` 取代）。

> 2026-12 例外记录：`core:qrscanner` 已并入 `feature:otp:impl` 的 `scanner` 子包。它唯一的消费方就是认证器，且 demo 的扫码示例已移除、不存在跨 feature 复用方；用户明确将其认定为认证器的业务能力。CameraX / ML Kit 的独占由规则 34 收窄到该子包路径强制；若未来出现第二个 feature 需要扫码，因 feature 间禁止互相依赖，必须重新抽回 core 引擎。

> ⚠️ **不要用「当前只有 1 个消费者」去否决引擎模块。** 引擎化的目的是消灭平台类型泄漏与 domain 端口污染，不是共享复用——消费者数量是结果，不是判据。`core:image-editor` 仅 `picture/impl` 消费属预期。
> 反过来也要注意：这条是「不要因为消费者少而下沉」，**不等于**「即使能力已下线也必须留着模块」——
> 播放能力随 `core:player` 与「视频播放」示例页一起移除，正属于后者。

### 扫码实现（`feature:otp:impl` 的 `scanner` 子包，2026-12 由 `core:qrscanner` 并入）

原 `:core:qrscanner` 模块已删除，4 个源文件迁到
`feature/otp/impl/src/main/java/com/miaowmiaow/feature/otp/scanner/`
（包名 `com.miaowmiaow.feature.otp.scanner`），单测镜像迁到同模块测试源集。

| 类型                                              | 用途                                                                           |
|---------------------------------------------------|--------------------------------------------------------------------------------|
| `QrCodeScannerContainer`                          | 相机预览 + ML Kit 识别；命中后关闭分析器、只回调一次，`restart()` 后重新开始   |
| `rememberQrScannerSession()` / `QrScannerSession` | 相机权限状态（含永久拒绝、跳系统设置）与扫描会话（`restart()` / `isScanning`） |
| `scanQrFromUri(context, uri)`                     | 从相册图片识别二维码（不依赖相机权限；Authenticator 的添加页使用）             |

未授权时容器不渲染相机，调用方按 `permissionStatus` 渲染自己的引导卡片；
相机启动失败（被占用 / 无可用相机）通过 `cameraError` 暴露，调用方决定提示；
取景框、扫描线与状态指示器属于产品 UI，通过 `overlay` slot 组合。
CameraX / ML Kit 的独占由规则 34 强制，且**收窄到上述 `scanner` 子包路径**——
认证器其余代码与其它 feature 仍不得直接引入。扫码颜色定义集中在 `QrScannerColors.kt`
（符合规则 24 的 `*Colors.kt` 约定）。

### 图片编辑引擎（`core:image-editor`）

2026-12 起提供**会话入口** `rememberImageEditorSession()`：编辑/裁剪状态、离开组合时的 `release()`、
进裁剪前的全尺寸合成（离主线程）、保存/编码的防重复与线程规则、贴纸解码，全部由
`ImageEditorSession` 负责；`feature/picture/impl` 只保留工具栏、文案、Toast 与导航。

对外公开面：

| 类型                                                  | 用途                                                                                                |
|-------------------------------------------------------|-----------------------------------------------------------------------------------------------------|
| `ImageEditorSession` / `rememberImageEditorSession()` | 唯一入口：`setSource` / `requestClip` / `saveEditor` / `saveClip` / `addStickerFromUri` / `release` |
| `ImageEditorState` / `ImageClipState`                 | 画布与工具命令（涂鸦、马赛克、撤销、旋转、重置）使用的状态                                          |
| `ImageEditorCanvas` / `ImageClipCanvas`               | 画布（由调用方决定布局位置）                                                                        |
| `SaveResult` / `ImageEditorMode` / `StickerAttrs`     | 引擎输出与 UI 参数                                                                                  |

`ImageSaveCoordinator`、`ImageEditorSaveRunner` 与 `ImageEditorSessionViewModel` 均已收为 `internal`；
保存作用域由内部的 `ImageEditorSessionViewModel` 提供（跟随 ViewModel，Activity 重建不会取消在途保存）。

使用约束：`rememberImageEditorSession()` 依赖宿主提供 `ViewModelStoreOwner`（Hilt 的 `hiltViewModel`）
与 Compose 组合；纯 Preview / 截图测试或非 Hilt 宿主不要构造会话，直接用
`ImageEditorState` + `ImageEditorCanvas`（裁剪用 `ImageClipState` + `ImageClipCanvas`）即可，
只有需要加载 / 保存 / 裁剪合成时才用会话。

### designsystem 与 ui 的边界

|               | `core:designsystem`                                              | `core:ui`                            |
|---------------|------------------------------------------------------------------|--------------------------------------|
| 内容          | `AppColors` / `AppTheme` / `LocalWindowSizeClass`                | `components/` / `mapper/` / `utils/` |
| 禁止          | import 任何项目内模块；出现 Composable 组件                      | 下探 data / network / database       |
| 新增色值/间距 | 色值一律入 `AppColors`；间距/圆角就地使用 dp（不做全局间距令牌） | 组件内不得出现 `Color(0xFF...)`      |

业务语义在 `core:ui` 里必须**参数化**：文案走 `ArticleFeedLabels`，图标走 `FeedCard` 的 `toggleCheckedIconRes` / `toggleUncheckedIconRes`；默认值只为兼容现有调用方，不代表固定语义。

### 全局装饰层（`app/pet`，2026-12 由 `:core:pet` 并入 `:app`）

漂浮宠物是跨**全部页面**的绘制层（由组合根挂载，feature 不直接消费），
行为逻辑（游动/打盹/受惊/跃起/穿越）只在 UI 层成立，因此不适合下沉到 domain。
它属于**产品内业务装饰能力**而非可复用 core 底座：只有 `MainActivity` 挂载一次，
不提供路由（不需要伪造 NavKey/api），也不允许其他模块直接使用。

**落点**是 `:app` 的 `app/pet` 包（包名 `com.miaowmiaow.app.pet`）。
「只有组合根能用、feature 不得使用」由 Gradle R7（禁止 `:core:` / `:feature:` 依赖 `:app`）
与 Konsist 规则「core and feature do not depend on app」强制——feature 模块既无法声明
`:app` 依赖（且会形成依赖环），也无法在编译类路径看到宠物类型，因此不需要独立模块边界。
宠物仍受 UI 层规则 11 / 23 约束（`isUiLayerFile()` 匹配 `/app/pet/`），且只使用
`core:designsystem` 的颜色令牌。

对外导出的公开类型（按本文档要求**先登记再使用**）只有一个入口：

| 类型          | 用途                                                                                                                            |
|---------------|---------------------------------------------------------------------------------------------------------------------------------|
| `FishPetHost` | 挂载入口：触摸观察 + 事件组装 + 装饰层。参数 `enabled` / `sizeScale` / `opacity` / `speedScale`，`content` 收「路由已变化」回调 |

> 2026-12 起装配整体下沉：`FishPet`、`FishPetTap/Swipe/Teleport`、`Modifier.fishPointerObserver`、
> `PetInputHub`、`TeleportGate` 全部 `internal`，调用方不再自己拼装观察器与装饰层。

> 穿越只在**导航返回栈变化**时发生（跳详情、返回、深链）；底部 tab 切换属于同页内容替换，
> 宠物维持"游过去"，因此不再需要 `feature → 组合根` 的页面切换信号。

限定：

- 公开签名只承载**参数**，不得出现 repository / usecase / `PetSettings` 一类领域或数据类型；
- 事件 id、时间戳、穿越判定与时钟读取都由本模块内部完成：时钟走构造注入
  （默认 `SystemClock.uptimeMillis()`），单测注入假时钟，**不在判断里直接取时间**；
- 宠物内部的绘制与行为实现（`FishPainter` / `FishSwimRuntime` / `FishLeap` 等）一律 `internal`，
  包括绘制入口 `drawFish`——没有第二个消费者就不对外暴露；
- Activity 重建后的**位置延续**由本模块自己承担（`FishMotion` 进 SavedState，见 `FishMotionSaver`）：
  组合根不需要持有/传入运动状态，也不要为此扩大 `configChanges`。

### 设置类数据的落点：端口 + 适配器（+ 应用级状态）

新增设置项（开关 / 滑杆 / 枚举）按这套落点写，**不要**再让 `core:database` 直接实现 domain 端口：

1. `core:data-contract`：适配器侧端口。字符串 KV 用通用的 `KeyValueLocalDataSource`（一个 key 一个字符串，
   不解释字段语义）；
2. `core:database`：`KeyValueLocalDataSourceImpl` 只转发读写并记录写入失败，不含任何字段语义；
3. `core:data-repository`：`XxxRepositoryImpl` 负责定义 key、缺键回退默认值、范围夹紧
   （出厂默认值不合法比"没有设置"更难排查：透明度 0 = 鱼看不见，用户无法自助恢复）；
4. 需要「Activity 重建后首帧就是真实值」时再加一层应用级状态：`core:domain` 的 `XxxState`
   （`StateFlow` 契约）+ `core:data-repository` 的 `XxxStateImpl`
   （`stateIn(appScope, SharingStarted.Eagerly, 默认值)`），组合根直接读它，不再订阅冷 Flow。
   > 它只解决**进程存活时的重建**；冷启动首帧仍是默认值（数据源异步首发射），属已知限制。

存量例外：深色模式仍由 `core:database` 的 `ThemeLocalDataSourceImpl` 直接实现 `ThemeRepository`
（规则 17 白名单成员）。**禁止新增同类实现**；迁移时改走上面第 1–3 步，并同步收窄规则 17 白名单。

## 五、机器可执行的约束

两套守卫**互补**：Gradle 校验「声明的边」，Konsist 校验「源码里的 import」。
`implementation(project(...))` 不产生 import 时 Konsist 感知不到；反之 Gradle 看不到越界引用。二者必须同时维护。

```bash
./gradlew verifyModuleDependencies                             # Gradle 守卫（配置缓存兼容）
./gradlew :app:testDebugUnitTest --tests "*Architecture*"      # Konsist 守卫
./gradlew checkArchitectureDocs                                # 文档生成区段新鲜度校验
./gradlew updateArchitectureDocs                               # 修改 config/*.json 后同步生成文档
```

两个守卫都可与 `check` 同批执行，不需要 `--no-configuration-cache`：依赖图在配置阶段采集成任务输入，
执行阶段不访问 `Project`。

### 资源守卫（`scripts/verify-splash-avd.py`）

开屏 `AnimatedVectorDrawable` 的失败模式是**静默**的：某个 `<target>` 找不到同名节点，
或 `pathData` 形变两侧命令序列不一致时，整份动画不播，但编译 / lint / 打包全部通过。
因此单独一条零依赖检查，CI 在构建前执行：

```bash
python3 scripts/verify-splash-avd.py     # 退出码 0=通过
```

检查三件事：目标名可解析、形变两侧命令序列一致、`pathData` 命令合法。
改完 `app/src/main/res/drawable/splash_bg.xml` 请先跑它——这个文件的数据由几何脚本生成，
参数记在文件头注释里。

### Gradle 守卫（`FragmjectAndroidDependencyGuardPlugin.kt`）

规则清单与依赖矩阵统一见 [`dependencies-policy.md`](./dependencies-policy.md) §6.5；矩阵数据源为 `config/architecture-policy.json`，
由 `./gradlew verifyModuleDependencies` 校验，文档生成区段由 `./gradlew checkArchitectureDocs` 校验。

### 覆盖率门槛（`verifyUnitTestCoverage`）

门槛数据源为 `config/coverage-gates.json`，模块清单由 Gradle 模型自动接线（无需在根脚本登记）。
任务自带各模块 `unitTestCoverageReport` 依赖，直接执行 `./gradlew verifyUnitTestCoverage` 即可完成生成 + 校验。

<!-- BEGIN:GENERATED coverage-gates -->
> 本区段由 `config/coverage-gates.json` 生成，**请勿手工编辑**；修改后运行 `./gradlew updateArchitectureDocs`。

定标规则：门槛 = 实测值 - 约 2pt 缓冲，涨上去就抬；每次重校把实测值记在 measured 字段。

| 模块 / 汇总                                 | 门槛 | 实测基准 | 说明                                                                                                                                                         |
|---------------------------------------------|------|----------|--------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `:app`                                      | 25%  | 27.1%    | 2026-12-19 宠物并入后重校：JVM 逻辑（深链/语义导航/宠物物理与行为）可测；其余为 Activity / Compose 导航骨架                                                  |
| `:core:android-platform`                    | 25%  | 27.5%    | 2026-12-21 死代码清理后重校（原 32/34.1）：删除高覆盖的文件 IO 冗余函数及对应单测后占比下降；文件 IO / 缓存 / 摘要 / Uri 转换可测，MediaStore 主体仍依赖设备 |
| `:core:data-contract`                       | 60%  | 62.5%    | 2026-12-21 死代码清理后重校（原 64/66.7）：SslConfig 的 equals/hashCode 样板压缩后占比下降；其余为 Retrofit / DataSource 接口，无实现逻辑                    |
| `:core:data-repository`                     | 79%  | 83.1%    | 2026-12-22 新增诊断仓储实现与单测后重测（原 81.5）                                                                                                           |
| `:core:database`                            | 58%  | 60.1%    | 映射 / LocalDataSource / KV 可测；Keystore 与迁移属设备 / 长链                                                                                               |
| `:core:diagnostics`                         | 86%  | 88.4%    | 2026-12-22 首次登记并校准：脱敏/编解码/存储配额/处理链/退出信息/轨迹清洗有 JVM+Robolectric 单测；AndroidExitInfoSource 设备读取与初始化接线未计入单测        |
| `:core:domain`                              | 94%  | 96.5%    | 2026-12-17 补测后实测                                                                                                                                        |
| `:core:image-editor`                        | 24%  | 25.7%    | 只统计 JVM 可测部分（保存管线、权限 / 会话状态、内容解析）                                                                                                   |
| `:core:navigation-runtime`                  | 10%  | 12.2%    | NavContentRegistry 的 inline register 只能在调用方计覆盖                                                                                                     |
| `:core:network`                             | 68%  | 70.2%    | 拦截器 / 日志 / 下载器 / 反序列化适配已覆盖                                                                                                                  |
| `:core:ui`                                  | 86%  | 88.9%    | 映射 / 文案 / 头像 / 状态工具可测                                                                                                                            |
| `:core:webview`                             | 19%  | 21.7%    | 权限 / 缓存设置 / 旁注 / 会话状态可测；WebView 容器与池主体仍依赖设备                                                                                        |
| `:feature:article:impl`                     | 63%  | 65.4%    | 2026-12-17 补测重校                                                                                                                                          |
| `:feature:auth:impl`                        | 98%  | —        | 2026-12-17 重校后锁定                                                                                                                                        |
| `:feature:calendar:impl`                    | 97%  | 99.0%    | 2026-12-22 拆分自 feature:demo 后首次校准：日历模型/农历/ViewModel 单测覆盖高，仅视觉基线不参与分母                                                          |
| `:feature:collection:impl`                  | 98%  | —        | 2026-12-17 重校后锁定                                                                                                                                        |
| `:feature:demo:impl`                        | 13%  | 14.9%    | 2026-12-22 日历拆出后重校（原 88/90.7）：仅剩演示页与 Photo，逻辑分母大幅缩减                                                                                |
| `:feature:diagnostics:impl`                 | 91%  | 92.9%    | 2026-12-22 拆分自 feature:user 后首次校准：DiagnosticsViewModel 单测覆盖，UI 按后缀排除                                                                      |
| `:feature:home:impl`                        | 82%  | —        | 2026-12-17 重校后锁定                                                                                                                                        |
| `:feature:otp:impl`                         | 62%  | 64.7%    | 2026-12-19 扫码并入后重校（原 83/85.4）；2026-12-22 模块由身份验证器更名为 otp 并重测                                                                        |
| `:feature:picture:impl`                     | 79%  | 81.1%    | 2026-12-17 补测重校                                                                                                                                          |
| `:feature:search:impl`                      | 94%  | —        | 2026-12-17 重校后锁定                                                                                                                                        |
| `:feature:user:impl`                        | 95%  | 97.6%    | 2026-12-22 诊断页迁出后重测（原 96.6）                                                                                                                       |
| `:security`                                 | 37%  | 39.7%    | StringFog 插桩后的产物；检测链 / 策略层可测                                                                                                                  |
| feature 逻辑层（汇总）（`:feature:*:impl`） | 79%  | 81.7%    | 2026-12-22 日历/诊断拆分与 otp 更名后汇总重校 81.7%                                                                                                          |
<!-- END:GENERATED coverage-gates -->

### Konsist 守卫（`app/src/test/.../architecture/`）

- 规则 1–11：分层方向 + Android framework 白名单/黑名单
  （含「domain 仅用 paging-common 不用 paging-runtime」、「契约层不得依赖 Android framework」；
  规则 11 对 UI 层（`core:ui` + `app/pet`）禁 `android.provider.*` / `ContentResolver` / `android.media.*` / `android.database.*`）
- 规则 1b：`core:domain` 的分页依赖仅限纯 JVM 的 paging-common（`PagingData` 载体），不得引入 paging-runtime
- 规则 12：feature 不得依赖数据平台与数据实现
- 规则 13：`android.webkit.*` 仅限 `core:webview`
- 规则 14：feature 内必须用 `hiltViewModel()`
- 规则 15：`CookieStore` 实现仅限 `core:webview`（`core:testing` 的 `FakeCookieStore` 只被 `testImplementation` 引用，作为测试替身豁免）
- 规则 16：`feature:*:api` 仅依赖导航契约
- 规则 17：`core:database` 只允许实现白名单内的 domain 端口
- 规则 18/19：业务成功码只能经 `ApiCode` 判断；`data-repository` 不得用 `runCatching`
- 规则 20：导航契约完整接入（方法禁止 `= Unit`；`Navigators` 字段 / `noop()` / app 实现必须齐全）
- 规则 21：`:app` 不得引用数据实现层（白名单登记制）
- 规则 22：`core:designsystem` 不得 import 任何项目内模块
- 规则 23：UI 层（`core:ui` + `app/pet`）不得下探 data / network / database（选择器共用 `isUiLayerFile()`，新增 UI 层模块只需改一处）
- 规则 24：`feature:*:impl` 不得硬编码 `Color(0x...)`（颜色一律进 `AppColors`，或集中到 `*Colors.kt`）
- 规则 28：单个生产文件不超过 500 行
- 规则 28b：原生源码（`security/src/main/cpp`）同样不得超过 500 行
- 规则 29：禁止新增 `*Dto` / `*DTO` 类（ADR-0001：`core:model` 为共享协议模型唯一落点）
- 规则 30：`core:model` 之外不得声明同名模型类（拦「原样复制」，与规则 29 拦「加后缀」互补）
- 规则 31：`coreExceptions`（`config/architecture-policy.json`）与 `dependencies-policy.md` §6.6 双向一致（新增 core 例外未登记即失败；已删除的例外残留在文档里也失败）
- 规则 31b：`app` → `core:*` 的能力型边（非数据/Hilt 聚合）必须在 §6.6 登记，防止 app 侧新增例外只写在守卫注释里
- 规则 32：认证屏幕（`feature:auth:impl` 的 `*Screen.kt`）不得使用 `rememberSaveable` / `rememberTextFieldState`（密码会经 `onSaveInstanceState` 进入 saved-state）
- 规则 33：密码输入不得使用已废弃的 `PasswordVisualTransformation`（统一走 `core:ui` 的 `WhiteSecureTextField`）
- 规则 34：CameraX / ML Kit 只允许出现在 `feature:otp:impl` 的 `scanner` 子包（其它 feature 与认证器其余代码不得直接引入）
- 规则 35：分层守卫同样覆盖「不写 import、直接用全限定名」的跨文件引用
- 另：`boundary selectors match real files` 防止选择器写错导致规则空转

## 六、常见误判（本项目踩过的坑）

1. **用「只有 1 个消费者」否决 core 引擎模块** —— 见 §四。
2. **契约方法写 `= Unit` 默认实现** —— 漏改 `AppXxxNavigator` 也能编译通过，运行时「点击无反应」。现已全部去掉默认实现（规则 20）。
3. **把「只有 1 处使用」的组件留在 `components/`** —— 要看消费者在哪，见 §三反模式 3。
4. **UI 模型定义在 ViewModel 源文件里** —— 见 §三反模式 2。
5. **通用组件里硬编码业务文案/图标** —— 必须参数化，见 §四。
6. **app 直接引用数据实现层** —— 装配应下沉到对应 core 模块；确需引用须登记进规则 21 白名单。
7. **大屏分栏与全屏页混淆** —— 未实现 `DetailPaneNavKey` 的即全屏页，请在 NavKey KDoc 里写明，避免后来者误以为是遗漏。
8. **跨 feature 直接引用 NavKey** —— 一律走语义 Navigator 接口（`LocalNavigators`）。

## 七、新增一个 feature 的步骤

1. `settings.gradle.kts` 增加 `include(":feature:{name}:api")` 与 `:impl`
2. api 模块：建 NavKey 路由表；`build.gradle.kts` 只声明 `api(project(":core:navigation-contract"))` + `navigation3.runtime`
3. impl 模块：按 §三建目录；`build.gradle.kts` 声明 core 白名单内的依赖
4. `nav/{Name}NavContentContributor.kt` 注册渲染器 + `di/` 里 `@IntoSet` 贡献
5. 需要新跳转时在 `core:navigation-contract` 加语义接口，并同步 `Navigators` 字段、`noop()`、`AppNavigators`、`@Binds`（4 处）：
   - **跨 feature** 跳转（其他 feature 要跳进来）：必须走语义接口，不得 import 目标 feature 的 NavKey（R3）；
   - **本 feature 内部**跳转：现阶段同样走语义接口——`NavigationDispatcher` 在 `:app`，feature 唯一可用的导航手段就是 `LocalNavigators`，没有第二条路。
   - 后续方向：若把「按 NavKey 导航」的能力下沉到 `core:navigation-*`，内部跳转改为直接用本 feature 的 NavKey，语义接口只保留跨域动作（届时同步本节）。
6. `app/build.gradle.kts` 加 `:feature:{name}:impl` 依赖（并在 `config/architecture-policy.json` 的 `modules` / `appAllowed` 登记，运行 `./gradlew updateArchitectureDocs` 同步文档）
7. `config/architecture-policy.json` 登记模块后运行 `./gradlew updateArchitectureDocs`；跑 §五的两条命令 + `./gradlew checkArchitectureDocs` + `./gradlew :app:assembleDebug`
8. 对照 `dependencies-policy.md` §6.11 变更 checklist 逐项确认（含 `config/coverage-gates.json` 登记新模块门槛）

# 命名与分包规范

- 日期：2026-12-22
- 适用范围：本仓库所有模块与 `build-logic`。本规范只约定命名与目录组织，不涉及运行期行为。

## 1. 文件名 = 主声明

- Kotlin 文件应尽量与其中**主要公开声明**同名（单一入口优先）。
- 允许「函数集合文件 / Compose 屏集合文件」例外：文件按职责命名，内部是多个顶层函数或私有辅助实现，不要求与某一声明同名。既有例外登记如下（新增需同表补充理由）：
  - `app/navigation/NavSideEffects.kt`（顶层副作用函数集合）
  - `app/navigation/DeepLinkMatchers.kt`（顶层函数/常量集合）
  - `app/navigation/StableEntryContentKey.kt`（单一顶层函数 `stableEntryContentKey`）
  - `app/navigation/AppNavigators.kt`（多个 `App*Navigator` 实现类）
  - `app/pet/ui/FishPetRenderer.kt`、`FishPainter.kt`、`app/pet/input/FishPetInput.kt`、`app/pet/motion/Fish{Actions,Startle,PoseFrames,Fx,Steering,Cruise}.kt`（绘制/运动函数集合）
  - `core/ui/mapper/ArticleFeedMapper.kt`（扩展函数集合）
  - `core/ui/utils/MetricsUtils.kt`、`HtmlUtils.kt`（工具函数集合）
  - `core/ui/components/NightSwitchSunMoon.kt`、`NightSwitchStyle.kt`（动画函数/样式值集合）
  - `core/ui/components/LoopPager.kt`、`PageScaffolds.kt`（多个公开 Composable）

## 2. 后缀与命名

- 禁止新增 `*Utils` / `*Manager` / `*Commons` 泛化后缀；新代码按职责命名（如 `ScreenWidth`、`ArticleFeedMapper`、`WebResourceCache`、`WebViewPool` 等）。既有文件不强制改名（避免无收益改名），但新增文件需遵循。
- UI 状态统一 `XxxUiState`（方向性约定，D5-2b 不在本轮强制改造；若改造，**不得同一步改变展示语义**，见行为变化 B-03）。
- 事件/一次性特效统一 `XxxUiEffect`。
- 导航 `NavKey` 文件与类名带模块前缀：`ArticleWebNavKey`、`SearchNavKey`、`PictureEditorNavKey`、`UserNavKey` 等；`NavKey` 文件拆分/合并保持现状（`AuthenticatorExportQrNavKey` 独立文件允许）。
- `feature` 下工具目录保持复数 `utils/`（D5-2d 已撤销，不得统一为 `util/`）。
- `feature` 下 `state/` 与 `model/` 二选一，不强制改名。
- `core:image-editor` 包名 `core.image.editor` 与 kebab 目录映射一致，登记为允许（D5-2f）。

## 3. 包与模块布局

- 目录与包：`kebab-case` 模块目录对应点分小写包名（如 `core/image-editor` → `core.image.editor`）。
- `feature/*/impl` 不强制增加 `.api` / `.impl` 包后缀（D5-2e 已撤销）。
- `feature:home` 的职责划分：`feature.home.ui.shell` 为导航壳（`MainScreen` / `MainViewModel` / `MainPaneSpec` / `SearchBar` / `TabContent`），`feature.home.ui.home` 为首页 feed。
- `core:diagnostics` 已按职责分包：`crash/`（崩溃捕获、信封、编解码、策略、上报格式）、`store/`（落盘仓库）、`redaction/`（脱敏）、`exitinfo/`（API 31+ 退出信息采集与轨迹清洗）。
- `build-logic/convention` 源文件按职责分组：`plugin/`（约定插件）、`policy/`（架构/守卫/覆盖率/稳定性策略与模型）、`task/`（校验与文档生成任务）、`shell/`（DEX 壳与资源混淆）、`security/`（安全配置、字符串插桩与策略）、`retrace/`（崩溃栈还原与 mapping 归档）；公共基础（`ProjectExtensions`、`AndroidBuildSupport`、`FragmjectUnitTestJvmArgs`）留在根包。
- 约定插件中 `fragmject.android.compose-runtime`、`fragmject.security.config` 因版本目录访问器前缀冲突保留硬编码 ID，不迁入 `libs.plugins.*`（R11）；新增插件 ID 前先确认无前缀冲突。

## 4. 变更约束

- 命名/分包调整属于等价重构：不改逻辑、不改 `SharedFlow`/`StateFlow` replay 与订阅时机、不改展示语义。
- `NavKey` 改名需同步检查 deep link、`stableEntryContentKey`（`KClass.qualifiedName`）与 `SavedState` 序列化键的测试断言。

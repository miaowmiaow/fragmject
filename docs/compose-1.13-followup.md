# Compose 1.13 落地跟进清单

> 状态：**待办 A 已落地（2026-11-30）；验证已执行，部分被环境 / 既有问题阻断**
>
> BOM `2026.11.01`（Compose 1.13.0 / Material3 1.5.0）已经在本仓库生效。本文记录升级之后
> 仍需处理的三件事：**清理已过时的兼容层**（已落地）、**验证新版本带来的行为变更**（待真机确认）、
> **按需采用新 API**（未做）。
>
> 事实来源：`gradle/libs.versions.toml`、`config.properties`、源码静态检索、本机 Gradle 依赖
> 缓存元数据，以及 AndroidX / Material3 官方发布说明；验证结论见 §7。

## 一、结论先行

| 问题 | 结论 |
|---|---|
| 是否还需要升级到 1.13 | **不需要**。BOM、Kotlin 2.4.21、compileSdk 37.1 均已就位 |
| Slider 的技术债 | **已处理**：两处旧重载 + 三处 `@Suppress("DEPRECATION")` + `docs/font-scale.md` 踩坑记录均已迁移 / 订正 |
| 输入框的技术债 | **已处理**：`ClearTextField` 迁到纯 state-based（`TextFieldState`，无 suppress），`SearchScreen` / `ShareArticleScreen` 改为 UI 持有文本状态；`WhiteTextField` 去掉已弃用的 `VisualTransformation` 参数（见 §3.2）；**待真机验证输入行为** |
| 最大剩余风险 | **1.5.0 的行为变更**：密码框混淆模式、BottomSheet 锚点、Checkbox 尺寸、`clickable` 音效 —— 均需真机确认（§4） |
| 是否追 1.14 alpha | **不追**，见 §6 |

## 二、现状：已经完成的部分

| 项 | 现状 | 证据 |
|---|---|---|
| Compose BOM | `2026.11.01` → Compose `1.13.0` / Material3 `1.5.0` | `gradle/libs.versions.toml:23,65` |
| Kotlin / KSP | `2.4.21` / `2.3.6`，Compose Compiler 插件随 Kotlin | `gradle/libs.versions.toml:40,43,114,133` |
| SDK | compileSdk `37` + minor `1`（即 37.1）、minSdk 26、targetSdk 37 | `config.properties:2-7`；`build-logic/.../ProjectExtensions.kt:27-29` |
| 文本状态 API | `TextFieldState` 已用于登录 / 注册 / 图片编辑 / `ClearTextField`，`SecureTextField` 已用于密码框 | `WhiteSecureTextField.kt:8`；`PictureTextSheet.kt:163-165` |
| 架构守卫 | 规则 32/33 禁止 `rememberTextFieldState` 存密码、`PasswordVisualTransformation` | `app/src/test/.../ArchitectureUiContractTest.kt:141-170`；`docs/layering.md:257-258` |
| Material 依赖 | M3 全面使用；M2 只剩 `material.icons.*`（图标库被 BOM 固定 1.7.8），无 M2 组件 | `FragmjectAndroidComposePlugin.kt:29-38` |
| 性能工具链 | baseline profile + macrobenchmark、`compose_stability_config.conf`、`verifyComposeStabilityConfig` | `benchmark/build.gradle.kts`、`app/build.gradle.kts:194` |

## 三、待办 A：清理已过时的兼容层 —— 已完成 ✅

### 3.1 Slider 迁移到 stateful 重载 ✅

Material3 1.5.0 的 `SliderState` 构造为 `(value, steps, trackRange)`：`valueRange` 现名
**`trackRange`**，`steps` 也从 `Slider` 参数移进 state；`onValueChange` 变为必填且位置改变。

实现选择：**用 `remember(key)` 重建 state 完成外部值单向同步**，而不是 `LaunchedEffect` 写
`state.value`。拖动期间外部值不变，本地 state 随手指更新；松手提交后外部值回流，重建 state
对齐，原 `remember(bodyFontSp)` 的语义保持不变。

| 位置 | 改动 |
|---|---|
| `feature/user/impl/.../setting/SettingScreen.kt` | 删除过时注释与 `@Suppress`；`remember(bodyFontSp) { SliderState(value, steps, trackRange) }` + `Slider(state = state, onValueChange = { state.value = it }, onValueChangeFinished = { onCommit(state.value) })` |
| `feature/user/impl/.../pet/PetSettingScreen.kt` | 同上，`remember(value, valueRange)`；删除 `LaunchedEffect(value) { current = value }` 与过时注释 |
| `core/ui/src/test/.../FontScaleScreenshotTest.kt` | 删除 3 处 `@Suppress("DEPRECATION")`，截图用 `Slider(state = remember { SliderState(15f, 6, 13f..20f) }, onValueChange = {})` |
| `docs/font-scale.md:215` | 踩坑记录改为「1.5.0 起已提供 stateful 重载，已迁移」 |

### 3.2 输入框组件迁到 state-based API ✅

Compose 1.13 弃用 `BasicTextField(value, onValueChange)` 与 `VisualTransformation`。
state-based `BasicTextField` **没有 `onValueChange` 回调**，`keyboardActions` 换成
`KeyboardActionHandler`，`TextFieldLineLimits` 在 `androidx.compose.foundation.text.input` 包，
所以不能原样保留 `value / onValueChange` 的外部签名（首轮尝试用 `TextFieldState` 做受控桥接，
编译即失败，已放弃）。最终做法：**文本状态上移到调用方，`ClearTextField` 只接收 `TextFieldState`**。

| 组件 / 调用点 | 改动 |
|---|---|
| `core/ui/.../ClearTextField.kt` | 签名改为 `ClearTextField(state: TextFieldState, onClear, ..., onKeyboardAction: KeyboardActionHandler? = null)`；内部 `BasicTextField(state = …, lineLimits = SingleLine, decorator = …)`；删除 `value` / `onValueChange` / `visualTransformation` / `keyboardActions` 与 `@Suppress("DEPRECATION")`。占位符与清除按钮按 `state.text` 判空；**刻意不把 `interactionSource` 传给 `BasicTextField`**，保持原来「聚焦态不影响下划线颜色」的外观 |
| `feature/search/impl/.../SearchScreen.kt` | `rememberSaveable { mutableStateOf(key) }` → `rememberTextFieldState(initialText = key)`；`searchText` 变为 `state.text.toString()` 只读快照；所有程序化赋值改 `setTextAndPlaceCursorAtEnd` / `clearText`；`onSearch` 改 `KeyboardActionHandler`；`SearchBarActions` 删除 `onTextChange` |
| `feature/collection/impl/.../ShareArticleScreen.kt` | 标题 / 链接各一个 `TextFieldState`，建在 `LoadingContent` 之外；通过 `snapshotFlow` **单向**推给 ViewModel（ViewModel 没有别处会写标题 / 链接，不需要双向同步，也就没有输入法组合期回写竞态）；点提交时同步再刷一次，避免最后一个字符还没推到 ViewModel；`openLink` 直接读 `linkState` |
| `core/ui/.../WhiteTextField.kt` | 删除 `visualTransformation` 参数；M3 value-based `TextField` 在 1.5.0 尚未弃用，暂保留（调用点：`LoginScreen.kt:95`、`RegisterScreen.kt:133`、`CalendarScreen.kt:104`） |
| `app/src/test/.../ArchitectureUiContractTest.kt` | 规则 33 的注释订正（`WhiteTextField` / `ClearTextField` 已不再暴露 `visualTransformation`）；规则本身不变 |

> 行为口径：搜索词现在随 `rememberTextFieldState` 保存 / 恢复（含光标位置），而此前是 `rememberSaveable`
> 的纯字符串；搜索框不涉及密码，不受规则 32（认证屏幕不得用 `rememberSaveable` / `rememberTextFieldState`）约束。
> `ShareArticleViewModelTest` 不依赖 UI，不受影响。

### 3.3 文档与注释同步 ✅

工作区原有未提交改动：`androidGradlePlugin 9.5.1 → 9.5.3`、`appcompat 1.7.0 → 1.8.0`
（`git diff gradle/libs.versions.toml`）。已同步；其中 appcompat 后来经查**全仓库已无任何使用**
（见 §7 的 androidTest 修复），连同版本目录条目与许可清单一行一并移除，上述 appcompat 的版本升级因此不再存在：

| 位置 | 改动 |
|---|---|
| `docs/dependencies-policy.md:13` | AGP `9.5.1` → `9.5.3` |
| `docs/third-party-licenses.md:37` | AGP `9.5.1` → `9.5.3`（appcompat 一行已随依赖移除） |
| `README.md:44` / `README.EN.md:32` | AGP `9.5.1` → `9.5.3` |

> `docs/third-party-licenses.md:20` 的 `androidx.camera 1.7.0` 是另一个库，未改动。

## 四、待办 B：行为变更验证（真机冒烟，未做）

| 变更 | 项目命中点 | 验证动作 |
|---|---|---|
| `SecureTextField` 默认混淆模式由 `RevealLastTyped` 改为 `TextObfuscationMode.System`（M3 1.5.0；Android 上取决于系统「显示密码」开关） | `WhiteSecureTextField.kt`；登录 1 处、注册 2 处密码框（`LoginScreen.kt:107`、`RegisterScreen.kt:145,159`） | **已显式固定**为 `TextObfuscationMode.RevealLastTyped`（即升级前行为，与系统设置无关）；要改成全程隐藏，把这一处换成 `Hidden` 即可三处统一生效。真机确认输入时最后一个字符会短暂显示。`AccountFormScreenshotTest.kt:49` 把 `fields` 留空，截图基线**不覆盖**密码输入 |
| `BottomSheetScaffold` / `ModalBottomSheet` 不再按布局高度自动移除 `PartiallyExpanded` 锚点，且 sheet 开始遵循 `MaterialTheme.motionScheme` | `WebScreen.kt:65-75`（`rememberBottomSheetState` + `SheetValue.PartiallyExpanded`）、`WebActionSheet.kt:39-40`、`WebScreen.kt:277` 展开/收起分支 | 小屏 / 横屏 / 全屏视频退出后确认半展开停靠位置；需要旧行为可用 `isBottomSheetPartiallyExpandedDeterministicEnabled` |
| `Checkbox` 尺寸与勾选标记按 M3 规范重算 | `AuthenticatorTransferScreen.kt:195` | 人工核对；`font-scale.md:206` 已注明 Authenticator 列表未纳入 Roborazzi 基线。可用 `ComposeMaterial3Flags.isCheckboxStylingFixEnabled` 对照 |
| UI 测试默认 `InputMode.Touch`（1.13），`junit4.v2` 中带单独参数的 `create*ComposeRule` 重载弃用 | `HomeFeedContentTest.kt:8,56` | **已显式化**：`createComposeRule(config = ComposeUiTestConfig(inputMode = InputMode.Touch))`；`TestFailurePolicy` 仍未接入，可留待 CI 优化 |
| `Modifier.clickable` 默认播放系统交互音效 | 全仓 clickable 数量较多 | 真机冒烟时确认听感与无障碍行为 |
| `MaterialTheme` 内部合并为单一 CompositionLocal；`LocalMotionScheme` 移除；`pinnedScrollBehavior` / `enterAlwaysScrollBehavior` 旧重载移除 | 源码中均未使用（静态检索 0 命中） | 无直接影响；`TitleBar.kt` 的 `@OptIn(ExperimentalMaterial3Api)` **已移除**（`CenterAlignedTopAppBar` 的当前重载与 `topAppBarColors` 在 1.5.0 已无实验注解，`basicMarquee` 在 foundation 1.13 也已稳定）。`WebScreen.kt:54,156,232,267`、`WebActionSheet.kt:26` **必须保留**：`SheetState` / `SheetValue` / `rememberBottomSheetState` / `BottomSheetScaffold` / `rememberBottomSheetScaffoldState` 在 1.5.0 源码中仍标 `@ExperimentalMaterial3Api` |

## 五、可选优化（§5.1 已落地，§5.2 评估后保留 / 不做）

### 5.1 已落地

| 方向 | 改动 | 说明 |
|---|---|---|
| `computedStateOf` 替代 `derivedStateOf` | `FishPetRenderer.kt:45`（布尔判断）、`GridSelectScreen.kt:106`（`containsKey`，每个网格项一个）、`WheelPicker.kt:48`（`listState.layoutInfo`） | `computedStateOf` 是公开稳定 API（`androidx.compose.runtime`），**不缓存结果**，每次读取都重算，但只在计算结果变化时才使读取方失效，所以适合这三处廉价计算；`remember` 仍保留以保持状态对象身份稳定。三处计算都是只读无副作用，符合其「calculation 不得写 state」的约束 |
| `FlexBox` 取代 `FlowRow` | `NavScreen.kt`（分类标签流）、`SearchScreen.kt`（热搜词流） | 两处原先都是纯默认参数的 `FlowRow`（左对齐、顶对齐、无间距），等价于 `FlexBox(config = { wrap(FlexWrap.Wrap) })`；配置提为文件级常量 `WrapRowConfig`，避免每次重组新建。FlexBox 默认 `alignItems = Start`、`alignContent = Start`、`NoWrap` 需显式改 `Wrap`，已处理。**需真机核对两处标签的换行与行距与改前一致** |

### 5.2 评估后保留 / 不做

| 方向 | 结论与证据 |
|---|---|
| `CapturedAnimatedVisibility`（逐处核对 11 处 `AnimatedVisibility`） | **全部不改**。它在 `visible=false` 时立刻移除子组合，退出动画改为绘制一张「最后一帧」截图，内容不再响应手势。只有「退出时内容依赖的状态同时被清空」才有收益：<br>• `ScanStatusIndicator.kt:47,70`、`EmptyState.kt:35`：`visible = true` 是常量，退出靠外层 `if` 直接移除，退出动画本来就不会播放，无收益；<br>• `YearPicker.kt:64`、`EditorBottomBar.kt:33,40`、`PreviewBottomSection.kt:31`、`PicturePreviewScreen.kt:88`、`WebProgressBar.kt:45`、`EditorSavingOverlay.kt:30`：内容依赖的参数 / 状态在退出期间仍由调用方持有，没有「被清空」的问题；`EditorSavingOverlay` 还刻意在退出期间继续拦截指针事件，换了会改变行为；<br>• **`MainScreen.kt:319`（详情面板）是唯一典型候选**（已手工保留 `shownDetailKey` 来撑退出动画），但**暂不迁**：面板渲染的是任意 `NavKey` 内容（文章页含 WebView，截图捕获不一定可靠），且面板宽度同时被 `listFraction` 驱动，而 `CapturedAnimatedVisibility` 在退出期间固定返回上一次测得的尺寸，两者的联动无法在本环境验证。如要做，需要在 Expanded 窗口（平板 / 折叠屏展开）上专门验证 |
| `LazyLayoutCacheWindow` 定制 ahead / behind 窗口 | 1.13 默认已启用窗口式预取，源码无需改动；收益以项目现有 benchmark 结果为准，不必为本项专门重采集 profile |
| 新图形能力（`PolygonShape` / `MorphPolygonShape`、渐进式 `Modifier.blur {}`） | 源码中 `RoundedPolygon` / `Modifier.blur` / `graphics-shapes` 均 0 命中，没有需要替换的手写实现，不要为了用新 API 而改 |
| `androidx.web:web:1.0.0-alpha01` 的 `WebContent` | 与项目自研 `WebViewPool` / `WebViewContainer` 场景重合，但库仍为 alpha 且 `WebSurface` 未发布，仅作观察 |
| 重组追踪、Compose 性能静态分析 skill | 属于流程更新，可接到已有的 `compose_stability_config.conf` + `verifyComposeStabilityConfig` + baseline profile 工具链上 |

## 六、明确不做

- **追 `1.14.0-alpha01`**：`gradle/libs.versions.toml:11` 明确「不要为了最新而升级」，
  `docs/dependencies-policy.md:27` 的策略是「BOM 月度跟进」，维持 `2026.11.01`。
- **按「Material 2 弃用」迁移图标**：M2 只剩 `material.icons.*`，且图标库被 BOM 固定在 `1.7.8`，
  没有 M2 组件使用，属于正常状态。
- **处理未使用的弃用 API**：`constraintlayout-compose` / `MotionLayout`、`RangeSlider`、
  `DeferredTransition`、`onFocusedBoundsChanged`、`ComposeUiFlags` 等在源码中均无调用。

## 七、执行与验证约定

1. 按 `gradle/libs.versions.toml:4-12`：改动全部写完后**统一验证一次**，不要中途反复触发构建。
2. 验证命令（本机 shell 需先指定 Android Studio 自带 JBR）：

   ```bash
   export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
   ./gradlew testDebugUnitTest assembleDebug
   ./gradlew :feature:home:impl:compileDebugAndroidTestKotlin
   ```

   第二条只编译 `HomeFeedContentTest.kt` 的 v2 测试配置，不触发 androidTest 资源链接。
   完整 `assembleDebugAndroidTest` 此前被 `feature:picture:impl` 的 AAPT 报错
   `Theme.AppCompat.DayNight.NoActionBar not found` 阻断，**已定位并修复**：根因不是缺依赖，
   而是该模块 `src/main/res/values/styles.xml` 里一份**全仓库无人引用**的 `Theme.Wan`
   （parent 为 AppCompat 主题）。已删除该文件，并移除 `picture` / `auth` 两处照抄的
   `testImplementation(libs.appcompat)` 绕过，`libs.appcompat` 也从版本目录与许可清单移除
   （详见 `docs/font-scale.md` 踩坑记录）。此前文档里「缺 `androidTestImplementation(libs.appcompat)`」
   是未经验证的推测，已更正。
3. 2026-11-30 验证记录：
   - `testDebugUnitTest`、`assembleDebug`：无编译 / 测试失败；
   - `:feature:home:impl:compileDebugAndroidTestKotlin`：**BUILD SUCCESSFUL**；
   - 完整 `assembleDebugAndroidTest`：删除 `Theme.Wan` 后 **BUILD SUCCESSFUL in 1m 31s**
     （首次尝试有 5 个 `mergeExtDexDebugAndroidTest` 失败，单独重跑与 `clean` 后重跑均通过，
     判断为与同时运行的 Gradle 进程互相干扰，非代码问题；该结论依据是复跑通过，未抓到首次的具体堆栈）；
   - `spawn helper` 问题（`:security:buildCMakeDebug` 启动 ninja、`app:processDebugResources`
     启动 aapt2 均失败）**已定位并解决**：JBR 原地更新后 `jspawnhelper` 与 JVM 版本不一致，
     在 `gradle.properties:9` 的 `org.gradle.jvmargs` 加
     `-Djdk.lang.Process.launchMechanism=FORK` 绕开 `posix_spawn`；
     **必须 `./gradlew --stop` 停掉旧 daemon 再构建**，否则旧 daemon 不带该属性。
     新 daemon 确认带 FORK 后 `./gradlew assembleDebug`：**BUILD SUCCESSFUL in 19s**；
   - 输入框迁移（§3.2）后再次执行 `./gradlew testDebugUnitTest assembleDebug`：
     **BUILD SUCCESSFUL in 1m 14s**（含 `ArchitectureUiContractTest` 等全部 JVM 单测）；
   - §5.1（`computedStateOf`、`FlexBox`）与 `TitleBar` 去 `@OptIn` 后再次执行同一命令：
     **BUILD SUCCESSFUL in 42s**。
     注意：JVM 单测**不覆盖**搜索框 / 分享页的真实输入行为，也不覆盖 `FlexBox` 换行效果，仍需真机验证（见 §4）。
4. 真机冒烟清单：登录 / 注册密码输入、设置页与宠物设置页滑块、搜索框 / 分享标题输入与清空、
   WebView 半展开面板、Authenticator 复选框、clickable 音效、列表分页、扫码、图片编辑、安全检测。
5. 提交前确认 §3.3 的文档版本号与 toml 一致，并在 PR 描述里附验证结论。

## 八、证据边界与参考

- 静态核查阶段未运行 Gradle；代码改造完成后按 §7 统一验证，验证结论写在 §7 之外，
  本文不预设「编译通过」。
- [Compose 1.13 发布博客（2026-11-18）](https://developer.android.com/blog/posts/jetpack-compose-november-2026-release)
- [Compose UI 1.13.0 发布说明](https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0)
- [Compose Material3 1.5.0 发布说明](https://developer.android.com/jetpack/androidx/releases/compose-material3#1.5.0)
- [Compose BOM 版本映射](https://developer.android.com/develop/ui/compose/bom/bom-mapping)

# 身份验证器生物识别锁

> 状态：**已实现**（2026-12-09，含宽限期与锁范围修正）。
> 目标模块：`feature:authenticator:impl`（锁屏与导出流程闸门）、`core:domain` + `core:data-repository`（锁开关持久化）。
> 验收：新增 27 条单测全绿、`:app` 45 条测试（含架构守卫）全绿、`assembleDebug` 通过、detekt 无告警；
> 行覆盖率 authenticator 78.7%（门槛 70%）、data-repository 76.9%（门槛 74%）。
> 参考实现：[HugeRivers/Authenticator](https://github.com/HugeRivers/Authenticator)，差异见 §五。

## 一、结论先行

| 问题 | 结论 |
|---|---|
| 能否实现 | **可行**。不新增 Gradle 模块、不改 `MainActivity` 基类、不修改 OTP 密钥模型 |
| 锁定范围 | **仅导出流程 2 个路由**（转移 / 导出二维码）。列表、添加不锁；详情弹窗不再展示 seed |
| 认证方式 | 生物识别（Class 2）+ **设备凭据兜底**（PIN / 图案 / 密码） |
| 锁定时机 | 退后台 **30 秒**后失效；离开导出流程 **2 秒**后失效（下次进入时结算）；流程内跳转不重复验证 |
| 保护强度 | **应用层闸门，不是密码学保护**。DB 中的 OTP 密钥仍不绑定用户认证（见 §3.3） |
| 默认开关 | **关闭**，用户主动开启；开启与关闭都必须先认证成功 |
| 依赖 | `androidx.biometric:biometric:1.4.0` + `androidx.biometric:biometric-compose:1.4.0`（2026-12-02 稳定版） |

## 二、现状与调研证据

| 事实 | 位置 |
|---|---|
| 验证器有 4 个路由，统一在 contributor 注册 | `feature/authenticator/impl/.../nav/AuthenticatorNavContentContributor.kt` |
| 列表页与详情弹窗已用 `FLAG_SECURE` 防截屏，但没有访问控制 | `.../utils/SecureWindow.kt`、`.../ui/list/AuthenticatorScreen.kt` |
| OTP 密钥已用 Keystore 加密落库，但**密钥不绑定用户认证**；注释写明「产品决策为不加应用锁」 | `core/android-platform/.../crypto/KeystoreSecretCipher.kt` |
| `MainActivity` 继承 `ComponentActivity`；清单 `configChanges` 已含 `orientation/screenSize/fontScale/density`，旋转不重建 | `app/.../MainActivity.kt`、`app/src/main/AndroidManifest.xml` |
| 版本基线：`minSdk 26`、`compileSdk 37.1`、Kotlin 2.5.0、AGP 9.5.3 | `config.properties`、`gradle/libs.versions.toml` |
| feature 不得依赖 `core:android-platform` / data 实现，但允许直接使用平台 UI 能力 | `ArchitectureLayeringTest` 规则 12、`docs/dependencies-policy.md` §6.3 |
| Navigation 3 为每个 scene 提供 `LocalLifecycleOwner`（只到 STARTED/RESUMED，随宿主 stop） | `navigation3-ui 1.2.2` 源码 |

## 三、可行性评估

### 3.1 依赖与 API

- `androidx.biometric 1.4.0`（2026-12-02 发布）提供 Activity Result 风格 API 与 `biometric-compose`。
- 新版 `registerForAuthenticationResult` 宿主为 **`ComponentActivity`**（1.4.0-alpha06 起），`BiometricPrompt` 也新增了
  `Context + LifecycleOwner + ViewModelStoreOwner` 构造器。已核对 1.4.0 源码：API 26/27 的指纹路径使用
  `AlertDialog`（`FingerprintDialogController`），**不依赖 `FragmentActivity` / `SupportFragmentManager`**。
  因此 `MainActivity` 保持 `ComponentActivity`，不需要像参考实现那样改成 `FragmentActivity`。
- AAR 元数据要求 `minCompileSdk 36.1`、`minSdk 24`；本项目 `compileSdk 37.1`、`minSdk 26` 均满足。
- `USE_BIOMETRIC` / `USE_FINGERPRINT` 由库清单合并，无需手改 app 清单（`USE_FINGERPRINT` 无 `maxSdkVersion`，属库行为）。
- 能力判定：`BiometricManager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)`。有生物识别走弹窗；只有 PIN 时走系统凭据页；
  API 26/27 无生物识别时库内部直接拉起 Keyguard 凭据界面。

### 3.2 架构

- 生物识别弹窗属于 **UI 层的平台交互**（与 `SecureWindowEffect` 同类），放在 `feature:authenticator:impl`，不新造 core 引擎。
- 唯一需要持久化的是「锁开关」，按 `PetSettingsRepository` 的既有模式加一个 domain 端口，实现落 `core:data-repository`
  （复用 `KeyValueLocalDataSource`），不触碰规则 17 的 `core:database` 白名单。
- 不新增模块、不改 `:app`、不改导航契约，`verifyModuleDependencies` 矩阵无需变更。

### 3.3 安全边界（必须明确）

这是**应用层导出闸门**，不是密码学保护，也不是全应用锁：

- **只保护 seed 的导出路径**：转移 / 导出二维码需要认证；列表的验证码、添加账户不要求认证。
  即它保护的是「长期凭据被带走」，不阻止「已解锁手机上临时验证码被冒用」。
- **详情弹窗不再展示 seed**：否则长按账户即可看到/复制单条密钥，绕过导出锁。密钥只经导出流程查看。
- **关闭锁本身需要认证**（设备已无认证方式时除外），否则列表不加锁的形态下任何人都能一键解除保护。
- 数据库中的 OTP 密钥仍由 Keystore 持有且不绑定认证，root / 取证级攻击者可在不经用户认证的情况下解密。
  这与 `KeystoreSecretCipher` 当前的定位一致，本次不改变。
- 若目标是「设备被攻破也不可读」，需要 `setUserAuthenticationRequired(true)` + `CryptoObject` 的独立立项
  （代价：生物特征增删导致 Key 永久失效、存量账户无法解密），不在本期范围。

### 3.4 异常场景

| 场景 | 处理 |
|---|---|
| 开关已开，但设备锁屏密码被移除 | 锁屏进入「无法验证」态，说明原因并提供**关闭锁**出口（二次确认），避免永久锁死；设置弹窗也允许直接关闭 |
| 开关状态尚未从 KV 读出 | 三态 `Loading`，**不渲染内容**，避免首帧闪出验证码 |
| 认证取消 / 失败 / 锁定 | 保持锁定，显示错误文案与手动「验证身份」按钮，不自动重复弹窗 |
| 生物识别临时不可用（HW_UNAVAILABLE 等） | 显示重试；同时保留「无法验证？关闭锁」出口，避免锁死 |
| 进程被杀 / 设备重启 | 内存会话丢失，重新认证 |
| 旋转 / 分屏 / 字体缩放 | Activity 不重建（`configChanges`），不重复认证 |
| 大屏 DetailPane | gate 包住 detail 内容；切到其他页面即视为离开验证器，重新进入需认证 |

### 3.5 测试

- 生物识别弹窗不可 JVM 单测；把**会话状态机、开关持久化、能力判定**抽成可注入接口后做纯 JVM 测试。
- 覆盖率口径：`unitTestCoverageReport` 已按 `*Screen*` / `*Dialog*` / `di/**` 等后缀排除 Compose 与 DI；
  UI 文件按该口径命名，逻辑放 Session / ViewModel，不靠 UI 文件凑分母。
- 现有下限：`feature:authenticator:impl` 70%、`core:data-repository` 74%（根 `build.gradle.kts` 的 `verifyUnitTestCoverage`）。

### 3.6 风险

| 风险 | 等级 | 应对 |
|---|---|---|
| `biometric-compose 1.4.0` 发布仅一周 | 中 | 只用最基础的 `rememberAuthenticationLauncher`；若出问题，退回同版本 `biometric` + Activity Result 注册（同样支持 `ComponentActivity`） |
| 传递引入 `androidx.fragment:1.3.6`（runtime） | 低 | 仅服务旧 API 兼容分支，不参与本项目代码；PR 里确认依赖解析无冲突 |
| 包体增量 | 低 | AAR 约 480KB + 18KB（压缩），实际 dex/资源增量百 KB 级；PR 附 APK 体积对比 |
| 多入口不一致 | 低 | 在 `AuthenticatorNavContentContributor` 给导出流程两个路由统一包 gate，一次覆盖 |

## 四、方案对比

| 方案 | 说明 | 结论 |
|---|---|---|
| **A. UI 闸门 + 设备凭据兜底（采用）** | 进入验证器需认证，后台即失效；密钥模型不变 | 成本低、风险可控、与现有架构一致 |
| B. Keystore 绑定用户认证 | `CryptoObject` 解密，真正密码学绑定 | 本期不做：enrollment 变更导致存量密钥失效 / 数据丢失，需独立迁移方案 |
| C. 全应用锁 | 锁整个 App | 超出本次范围，且本项目没有应用锁基础设施 |
| D. 自研 `KeyguardManager` / `FingerprintManager` | 不引库 | OEM 兼容成本高，放弃 |

## 五、参考实现：HugeRivers/Authenticator

### 5.1 它怎么做的

- `MainActivity : FragmentActivity`，在 `setContent` 最外层用 `BiometricLockScreen(biometricEnabled) { AppNavigation() }`
  包住整个 App。
- `BiometricLockScreen` 用 Compose `remember` 持有 `isUnlocked / showRetry / isLoading`；`LaunchedEffect(biometricEnabled)`
  在进入或开关变化时自动弹一次传统 `BiometricPrompt`；成功后 `isUnlocked = true` 才组合内容。
- `canAuthenticate(BIOMETRIC_STRONG)`，否则显示重试；`PromptInfo` 只设标题/副标题/取消按钮，**无设备凭据兜底**。
- 开关存 Preferences DataStore（`biometric_enabled`，缺键 false），设置页直接写，不校验能力、不需要先认证。
- 单功能 App，因此「锁整个 App」等价于「锁验证器」；README 明确「仅应用层防护，不能替代系统级加密」。

### 5.2 不能照搬的点

| 问题 | 现象 |
|---|---|
| 退后台不重锁 | `isUnlocked` 只在根组合的 `remember` 里，后台返回不重建，仍是解锁态 |
| 首帧泄露 | `collectAsState(initial = Settings())` 默认关闭，DataStore 回值前会先渲染一帧内容 |
| 强生物识别且无凭据兜底 | 只有弱人脸、或「无生物识别但有 PIN」的设备会被判失败 |
| 凭据移除会锁死 | `canRetry` 恒为 true，`!canRetry` 是死代码；删除生物识别后无限失败且无法关闭开关 |
| 开关可被直接关闭 | 拿到已解锁手机即可一键解除保护 |
| 状态不可测 | 全在 Composable 内，没有 ViewModel / 单测 |

### 5.3 借鉴点

- 「未解锁不组合内容」的硬闸门形态（非遮罩）。
- 进入自动弹一次 + 失败给显式重试按钮的交互。
- 默认关闭、定位为应用层防护的产品口径。

## 六、落地设计

### 6.1 行为定义

- 默认关闭；入口在验证器列表顶栏的锁图标，弹窗内提供开关。
- 开启后：
  - **进入导出流程**（转移 / 导出二维码）需要认证；列表、添加不要求认证；
  - 详情弹窗只展示账户名与算法参数，**不展示 seed**（seed 只经导出流程查看）；
  - 应用退到后台后 **30 秒内**回来不重新认证（导出时短暂切出去查收件人 / 转存二维码）；
    超过 30 秒会在后台自动失效，回到前台时直接是锁屏，不会再闪出上一次的画面；
  - 离开导出流程后 **2 秒内**重新进入不重复认证，超过 2 秒再次进入需要认证；
  - 转移 ↔ 导出二维码之间跳转不重复认证；
  - 进程重启后重新认证；
  - **开启与关闭开关都必须先认证成功**；设备已无可用认证方式时允许直接关闭（避免锁死）。
- 弹窗请求：`minStrength = Class2` + `Fallback.DeviceCredential` + 自定义「取消」。
  回退项顺序固定为设备凭据在前（Android 16.1 以下只取第一个回退项）。

### 6.2 状态机

```
LockSession（feature 内 @Singleton）
  unlocked: StateFlow<Boolean>
  activeGates: Int
  leftAt: Long?           // 离开验证器的时间点
  backgroundedAt: Long?   // 退到后台的时间点
  onGateEntered()     -> 离开超过 REENTRY_GRACE_MS 才 lock（新 entry 的 ViewModel init 调用）
  onGateAttached()    -> activeGates++
  onGateDetached()    -> activeGates--; 归零只记录 leftAt，不立即锁
  onAppBackground()   -> 记录 backgroundedAt，并在 BACKGROUND_GRACE_MS 后 lock
  onAppForeground()   -> 取消待锁定；已超宽限期则兜底 lock
  unlock() / lock()   -> 同时清理两个时间点与待锁定任务
```

- **页面切换不锁**：新旧 scene 同时在组合中（`AnimatedContent`）时计数不为 0；即使出现瞬时的
  0 → 1 间隙，卸载只记录 `leftAt`，真正的判定发生在下次进入（`onGateEntered`），因此
  「列表 → 导出」不会被先后顺序误伤。
- **后台有 30 秒宽限**：`ON_STOP` 只启动延时锁定，`ON_START` 在宽限内取消；超过宽限期由延时任务
  在后台完成锁定，避免回到前台时先闪出上一次的验证码画面。Doze 可能拖延延时任务，`onAppForeground`
  还会按业务时钟兜底判定一次。
- 后台计时挂在 `LocalLifecycleOwner` 的 `ON_STOP`（Navigation 3 的 scene owner 随宿主 stop），
  不额外引 `lifecycle-process`。
- `Loading / Locked / Unlocked` 三态由 `stateIn` 的初始值保证：首帧是 `Loading`，开关流首次发射后才切到
  `Unlocked / Locked`，不会把「未读出」误当成「未开启」而闪出验证码。

### 6.3 分层与文件清单

**新增**

| 文件 | 职责 |
|---|---|
| `core/domain/.../authenticator/AuthenticatorLockSettings.kt` | `observeEnabled(): Flow<Boolean>`、`suspend setEnabled(Boolean)`（无 Android 类型） |
| `core/data-repository/.../AuthenticatorLockSettingsImpl.kt` | KV key `authenticator_lock_enabled`，缺键默认 false |
| `feature/authenticator/impl/.../lock/AuthenticatorLockSession.kt` | 上述状态机（进程内 `@Singleton`，后台延时锁定） |
| `.../lock/AuthenticatorLockScope.kt` | 锁会话专用 `CoroutineScope` 限定符 |
| `.../lock/AuthenticatorLockViewModel.kt` | 合并开关 + 会话 → `Loading/Locked/Unlocked`；`onAuthSucceeded`、`onAppBackground`、`disableLock` |
| `.../lock/AuthenticatorLockScreen.kt` | gate + 锁屏 UI（含返回顶栏、无法验证态）；文件名落在覆盖率排除口径 |
| `.../ui/list/AuthenticatorTopBar.kt` | 列表顶栏（导出 + 锁设置入口）；从主文件拆出以满足 500 行架构守卫 |
| `.../lock/AuthenticatorLockSettingsDialog.kt` | 开关弹窗 + 开启前认证 |
| `.../lock/AuthenticatorLockSettingsViewModel.kt` | 开关状态、能力判定、落盘（认证在弹窗内完成） |
| `.../lock/BiometricCapability.kt` | `fun interface`，隔离 `BiometricManager`，保证 ViewModel 可单测 |
| `.../di/LockModule.kt` | `@ApplicationContext` 提供 `BiometricCapability` |
| 测试：`AuthenticatorLockSessionTest`、`AuthenticatorLockViewModelTest`、`AuthenticatorLockSettingsViewModelTest`、`AuthenticatorLockSettingsImplTest` | 见 §7.1 |

**修改**

| 文件 | 改动 |
|---|---|
| `gradle/libs.versions.toml` | 新增 `androidxBiometric = "1.4.0"` 与两个 library |
| `feature/authenticator/impl/build.gradle.kts` | 显式声明两条依赖 |
| `.../res/values/strings.xml` | 锁屏 / 开关 / 错误文案 |
| `.../nav/AuthenticatorNavContentContributor.kt` | 仅转移 / 导出二维码两个路由包 `AuthenticatorLockGate` |
| `.../ui/list/AuthenticatorScreen.kt` | 顶栏改为 `AuthenticatorTopBar`；详情弹窗移除 seed 行 |
| `core/data-repository/.../di/RepositoryModule.kt` | `@Binds` 绑定新端口 |
| `docs/third-party-licenses.md` | 登记 `androidx.biometric` 1.4.0（Apache-2.0） |
| `core/android-platform/.../KeystoreSecretCipher.kt` | 更新「不加应用锁」的过时注释：锁在 UI 层，密钥仍不绑定认证 |
| `docs/hardening-assessment.md` §3.5（可选） | 补一句「生物识别锁是 UI 闸门，不改变字段加密模型」 |

### 6.4 关键实现点

1. **首帧不泄露**：gate 的初始态是 `Loading`，开关流首次发射后才进入 `Unlocked/Locked`；
   离开导出流程后的宽限判定放在 ViewModel `init`（早于首帧），不会先渲染内容再切锁屏。
2. **后台宽限**：`ON_STOP` 只启动 `BACKGROUND_GRACE_MS` 延时锁定，`ON_START` 取消并兜底判定；
   设备凭据页会把宿主 stop，认证成功后 `unlock()` 取消待锁定，取消验证则保持锁定。
3. **流程内跳转不重锁**：gate 用引用计数，归零只记录离开时间；即使切换时计数瞬时归零，
   也要等下次进入且超过 `REENTRY_GRACE_MS` 才锁定，不要在任何 `onDispose` 里直接锁。
4. **能力与兜底**：`canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)`；`NONE_ENROLLED / NO_HARDWARE` 走「无法验证」出口，
   `HW_UNAVAILABLE` 只提示重试。
5. **错误码映射**：`ERROR_CANCELED / ERROR_USER_CANCELED / ERROR_NEGATIVE_BUTTON` → 已取消；
   `ERROR_LOCKOUT / ERROR_LOCKOUT_PERMANENT` → 尝试过多；其余展示系统 `errString`。
6. **开关安全**：开启与关闭都必须认证成功才落盘（设备无认证方式时允许直接关闭）；
   能力不可用时禁止开启并说明原因。
7. **多入口一致**：只在 contributor 包一层，不在各 Screen 内重复写 gate。

示意（弹窗请求）：

```kotlin
val request = AuthenticationRequest.biometricRequest(
    title = stringResource(R.string.authenticator_lock_prompt_title),
    AuthenticationRequest.Biometric.Fallback.DeviceCredential,
    AuthenticationRequest.Biometric.Fallback.CustomOption(
        stringResource(R.string.authenticator_lock_cancel),
    ),
) {
    setSubtitle(stringResource(R.string.authenticator_lock_prompt_subtitle))
    setMinStrength(AuthenticationRequest.Biometric.Strength.Class2)
}
launcher.launch(request)
```

### 6.5 依赖与资源

```toml
[versions]
androidxBiometric = "1.4.0"

[libraries]
androidx-biometric = { group = "androidx.biometric", name = "biometric", version.ref = "androidxBiometric" }
androidx-biometric-compose = { group = "androidx.biometric", name = "biometric-compose", version.ref = "androidxBiometric" }
```

`feature:authenticator:impl` 新增 `implementation(libs.androidx.biometric)` 与
`implementation(libs.androidx.biometric.compose)`（显式声明，不依赖传递）。

新增字符串（`values/strings.xml`）：锁标题/说明/按钮、开启前验证标题、取消、失败、锁定、不可用、
「关闭生物识别锁」确认文案。

### 6.6 文档同步

- `docs/third-party-licenses.md` §一：登记 `androidx.biometric`（Apache-2.0）。
- `KeystoreSecretCipher` KDoc：删除「产品决策为不加应用锁」的表述，改为「Keystore 做静态防导出；应用锁在
  `feature:authenticator` 的 UI 层，不改变密钥与认证的绑定关系」。
- 本文档状态在实现完成后更新为「已实现（日期）」并补验收结论。

## 七、测试与验收

### 7.1 单元测试

| 用例 | 断言 |
|---|---|
| 初始状态 | 会话锁定；开关流未发射时 gate 为 `Loading` |
| 认证成功 | `unlock()` 后 gate 为 `Unlocked` |
| 退后台宽限内回来 | 10 秒内 `onAppForeground()` 仍为 `Unlocked` |
| 退后台超宽限 | 超过 30 秒自动进入 `Locked` |
| Doze 拖延延时任务 | 业务时钟超宽限时，`onAppForeground()` 兜底锁定 |
| 离开验证器 | 最后一个 gate 卸载不立即锁；超过 2 秒再进入才 `Locked` |
| 页面间切换 | 计数不归零、或瞬时归零后的宽限期内，都不锁定 |
| 开关缺键 | 默认 `false` |
| 开启 / 关闭流程 | 均只有认证成功才落盘；设备无可用认证方式时允许直接关闭；取消不落盘 |
| 能力不可用 | 开关置灰；锁屏给出关闭锁出口 |

### 7.2 真机矩阵

| 场景 | 预期 |
|---|---|
| API 26 / 28（仅 PIN） | 拉起系统凭据页，验证后进入 |
| API 26 / 28（有指纹） | 指纹弹窗，可切 PIN |
| API 33+（指纹 / 人脸） | 系统生物识别弹窗 |
| 未设锁屏密码 | 无法开启，文案说明原因 |
| 开启后移除锁屏密码 | 锁屏显示「无法验证」，可关闭锁并继续；设置弹窗允许直接关闭 |
| 列表复制验证码 / 添加账户 / 详情弹窗 | **不要求验证**；详情不含 seed |
| 点「导出」进入转移页 | 要求验证；取消则停留在锁屏，返回列表 |
| 导出流程内切到其他 App（30 秒内）→ 回来 | 不重新验证 |
| 导出流程退后台超过 30 秒 → 回前台 | 重新验证，且不闪出上一次画面 |
| 离开导出流程 → 2 秒后再次进入 | 重新验证 |
| 旋转 / 分屏 | 不重复验证 |
| 开发者选项「不保留活动」 | 重建后再进入导出需要重新验证 |
| 关闭锁 | 需要先验证；验证取消则锁保持开启 |
| 深色 / 浅色、TalkBack | 文案与语义正常；未解锁时导出页面不组合二维码内容 |

### 7.3 命令

按项目约定，全部改动完成后统一跑一次，避免重复编译。实际执行：

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:assembleDebug :app:testDebugUnitTest \
  :feature:authenticator:impl:testDebugUnitTest :core:data-repository:testDebugUnitTest \
  verifyModuleDependencies detekt

# 覆盖率单独出报告（测试任务已带 JaCoCo，不会重编译）
./gradlew :feature:authenticator:impl:unitTestCoverageReport \
  :core:data-repository:unitTestCoverageReport
```

结果：新增 27 条单测（Session 10 / 闸门 VM 10 / 开关 VM 3 / 数据实现 4）全绿；
`:app` 45 条测试全绿（含 7 条架构守卫，`AuthenticatorScreen.kt` 拆分后 471 行）；
`assembleDebug`、`verifyModuleDependencies`、detekt 通过。
`verifyUnitTestCoverage` 全量任务未单独执行（需跑全仓单测），两处门槛用模块报告人工核对：
authenticator 78.7% ≥ 70%，data-repository 76.9% ≥ 74%。
调试包已通过 `adb install -r` 安装到已连接设备（PGEM10 / Android 16）。

## 八、实施顺序与工作量

| 步骤 | 内容 | 状态 |
|---|---|---|
| 1 | 依赖 + domain 端口 + data 实现 + 绑定 | 已完成 |
| 2 | `LockSession` + `LockViewModel` + 单测 | 已完成 |
| 3 | gate / 锁屏 / 设置弹窗 + 文案 + contributor 接线 | 已完成 |
| 4 | 文档同步 | 已完成 |
| 5 | §7.2 真机矩阵、APK 体积对比 | **待执行**（需带生物识别的设备） |

## 九、已采用的默认值（如需调整再改）

1. **默认开关**：关闭（升级后行为不变）。
2. **锁定范围**：仅导出流程（转移 + 导出二维码）；列表、添加不锁，详情不展示 seed。
3. **锁定粒度**：退后台 30 秒后、离开导出流程 2 秒后要求认证；流程内跳转不重复验证。
   两个宽限期是 `AuthenticatorLockSession` 的常量，按安全/体验取舍直接调整。
4. **设备凭据兜底**：允许（`BIOMETRIC_WEAK or DEVICE_CREDENTIAL`），避免无生物识别设备不可用。
5. **开关入口**：验证器列表顶栏锁图标；开启与关闭都要认证。
6. **弹窗时机**：进入锁定态自动弹一次，失败/取消后改为手动按钮。
7. **Keystore 认证绑定**：本期不做（见 §3.3、§四）。

## 十、本期不做

- Keystore 密钥绑定用户认证（`CryptoObject`）与存量数据重加密。
- 全应用锁（本锁只覆盖导出流程）。
- 生物识别失败次数限制、防暴力尝试（交由系统锁屏策略）。
- 隐藏「跳过验证」类调试开关；release 与 debug 行为一致。

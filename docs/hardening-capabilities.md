# 加固能力说明

应用的安全加固由顶层 `:security` 模块（`com.miaowmiaow.security`，native 库 `libappsecurity.so`）与构建期插件共同提供，覆盖签名/篡改防护、SO 保护、运行环境检测、字符串加密、资源混淆、DEX 壳与字段级数据加密。DEX 壳的构建、发布与排障见 [`dex-shell-handover.md`](./dex-shell-handover.md)。

## 能力总览

| 能力                 | 实现                                                                                                            | 入口 / 默认状态                                                          | 生效范围                    |
|----------------------|-----------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------|-----------------------------|
| 签名与篡改防护（H1） | 期望证书摘要编译进 so；native 守护线程复验；Java 检测引擎                                                       | release 默认生效；`SecurityConfig.expectedSignatureSha256` 仅作 JVM 回退 | release；debug 由宿主不安装 |
| SO 保护（H3）        | release strip；`JNI_OnLoad + RegisterNatives`；`.text`/`.rodata` 逐页 CRC；RWX 检测；Frida/Root 特征下沉 native | 默认生效；`SecurityCheck.PLT_HOOK` 默认关闭                              | release                     |
| 运行环境检测（H5）   | `SecurityGuard` / `SecurityConfig`；命中统一为 `SecurityHit(reason, severity)`                                  | Root/模拟器默认 `Action.WARN`，可配置为 `BLOCK`；CRITICAL 直接终止       | release                     |
| 字符串加密（H2）     | ASM 插桩 + 类内解密                                                                                             | `-PenableStringFog=true`；密钥 `-PstringFogKey=<十进制>`                 | 开启后的构建                |
| 资源混淆（H4）       | aapt2 缩短资源路径后处理并重签                                                                                  | `-PenableResObf=true` → `app-release-resobf.apk`                         | 开启后的构建                |
| DEX 壳（H6）         | 业务 dex 加密为载荷 + 最小壳 dex；内存加载 + 替换 `LoadedApk.mClassLoader`                                      | `-PenableDexShell=true` → `app-release-shell.apk`                        | 开启后的构建                |
| 字段级加密           | `KeystoreSecretCipher`（AES-256-GCM，Keystore 持有密钥、随机 IV）；`UserFieldCipher`                            | 默认生效                                                                 | 运行期本地数据              |

统一旁路：`-PdisableHardening=true` 关闭全部构建期加固项（含 `:security` 默认开启的 StringFog），用于升级 AGP/Kotlin/ASM 时先出未插桩基线包定位问题。

## 签名与篡改防护

- **期望摘要**：构建期由 CMake 注入 `expected_sig.h`（`SEC_EXPECTED_SIG_SHA256`），native 用 `dladdr` 从 so 真实加载位置推导 APK 路径，读取 APK 签名块（优先 v3、再 v2）比对。多渠道可用逗号分隔写入多个摘要。
- **native 守护**：release 下 so 加载时以 `SEC_AUTO_GUARD=ON` 启动守护线程，每 5 秒复验；不匹配时 native 输出 `kMismatch`，1200ms 后 `SIGKILL`，不依赖 Java 分支。debug 下不启用。
- **宿主安装**：release 在 `FragmjectApplication.attachBaseContext` 同步调用 `SecurityGuard.install(...)`；debug 直接跳过。库内没有 `debugBypass`、`skipBuildTypes` 或公开 `uninstall()`。
- **加载与失败语义**：`:security` 自带的 `SecurityInitProvider` 负责加载 so；`requireNative = true` 时 so 缺失或加载失败即按 `internal.native_unavailable` 阻断。签名判定 fail-closed：so 内存在 pin 但 native 返回 unknown 时按失败处理；只有未配置 pin 或 native 不可用才回退 JVM 查询。
- **改包判定**：`debuggable=true` 且 `BuildConfig.DEBUG=false` 被判定为篡改并阻断。
- **命中提示**：`MainActivity` 在搭建业务 UI 前读取 `SecurityGuard.isBlocked()` 与 `blockingMessage()`，展示“安全提示 + 原因”并跳过首页预热；进程随后被 native 终止。
- **日志**：安全关键路径统一使用 `Log.e`（release 中 R8 会裁剪 `Log.v/d/i/w`），日志 TAG 为 `AppSecurity`。

边界：期望摘要以明文存在于 so `.rodata`，可被改写后重打包；CRC 不能发现静态重打包；客户端签名校验只提高改包成本，不构成服务端信任根。

## SO 保护

- release 默认 strip；通过 `JNI_OnLoad + RegisterNatives` 动态注册，导出符号仅保留 `JNI_OnLoad`。
- `.text` 与 `.rodata` 逐页 CRC：页大小取 `sysconf(_SC_PAGESIZE)`，16KB 页设备自动按 16KB 校验；失败时报告 `mismatched / first` 定位页。
- 检测项：RWX 映射、调试器/Frida/匿名可执行段、Root/模拟器特征、关键段完整性；Frida/Root 特征表位于 native，Kotlin 侧不放特征串。
- GOT/PLT 劫持检测覆盖 22 个敏感导入，默认通过 `SecurityCheck.PLT_HOOK` 关闭；矩阵构建可用 `-PenablePltCheck=true` 开启。
- 保留边界：CRC32 非密码学哈希；逐页 CRC 不覆盖 `.data`/`.got`；RWX 只能发现未恢复权限的 hook；GOT 检测默认关闭。

## 运行环境检测与处置

- 命中模型：`SecurityHit(reason, severity)`；`CRITICAL` 命中（调试器、Frida、匿名可执行段、CRC、签名、完整性等）立即阻断。
- `rootAction` / `emulatorAction` 为三态控制（默认 `WARN`，可设 `BLOCK`）；默认不因 Root 或模拟器终止浏览/收藏等主链路。
- 检测自身连续失败达到阈值时进入降级：只放松 `env.*` 与内部事件，`integrity.*`、`injection.*`、`debugger.*`、`tamper.*` 始终阻断。
- 防重复：阻断决策使用 `AtomicBoolean.compareAndSet`；Java 兜底由 `try/finally` 保证执行；`block()` 的延迟终止由 `blockGraceMs`（默认 1200ms）控制，避免启动阶段被系统反复拉起。
- 检测轮询：`injectionScanIntervalMs` 默认 5s；native 以约 100ms 短时快照复用 `/proc/self/maps`，避免每项检测各自解析。
- 匿名可执行段默认阈值 `anonExecThreshold=1`，白名单覆盖 Android 12+ 的 `[anon_shmem:dalvik-` JIT 段名。

## 字符串加密（H2）

- ASM 插桩把敏感字符串改为类内解密；开关 `-PenableStringFog=true`，密钥由 `-PstringFogKey` 指定，只接受十进制（如 `0x1234` 写成 `4660`）；非法值在配置阶段直接失败并提示属性名与原值。
- 跳过 `_Hilt*` 与 `*LazyMapKey`，避免破坏 Hilt 运行时依赖查找；`Class.forName` / `Enum.valueOf` / `getIdentifier` 后的常量保持明文。
- 默认密钥为 `0x5A3C`，可按版本轮换。

## 资源混淆（H4）

- `-PenableResObf=true` 在 `aapt2` 产物基础上缩短资源路径并重签，输出 `app-release-resobf.apk`。
- 开启 DEX 壳时资源混淆与打壳串行：打壳消费 resobf 产物；此时只有 `app-release-shell.apk` 可发布。

## DEX 壳（H6）

- 业务 dex 经“deflate → XOR → STORED”生成载荷；壳 dex 纯 Java、零依赖，由 `StubApplication` 在 `attachBaseContext` 中校验并加载。
- 三重校验：payload 整体 SHA-256（`assets/payload/sum.txt`）、壳 dex CRC32（`assets/payload/shell.txt`）、APK 签名（H1）。前两者失败时壳不加载（fail-closed）。
- 依赖 hidden API 反射替换 `LoadedApk.mClassLoader` / `mApplication` / `ActivityThread.mInitialApplication`；Android 大版本升级需要复验。
- 开关、产物、构建图、排障与还原见 [`dex-shell-handover.md`](./dex-shell-handover.md)。

## 本地数据加密范围

- **加密字段**：
  - Authenticator 的 OTP `secret`（Base32 种子）入库前经 `KeystoreSecretCipher` 加密（AES-256-GCM，密钥由 Android Keystore 持有、不导出、随机 IV），`otp_account` 表只存密文列。
  - `user` 表的 `username` / `nickname` / `icon` 使用同一 Keystore 密钥按字段加密（密文带 `v1:` 前缀 + Base64）；解密失败降级为 `null`。未迁移的旧明文行在下次登录/资料刷新时被密文覆盖。
  - 登录令牌与密码不写入应用数据库；登录态由系统 WebView Cookie 维护，`User.token` 标 `@Ignore`。
- **明文范围**：收藏、搜索历史、KV、文章与导航缓存等 Room 数据，以及图片缓存，均为应用私有目录明文。WebView 缓存不加密，依靠身份分区、落盘闸门、登出清理目录隔离。
- **应用锁**：`feature:otp` 的生物识别锁是 UI 闸门（防止已解锁设备被他人打开验证器），不改变 Keystore 密钥绑定，不提供“设备被攻破后不可读”的保证。
- **新增敏感字段规则**：本地新增 token、支付凭证、生物识别等敏感字段时，只对该字段使用 Keystore 包装，不做全库加密。

## 发布与构建入口

```bash
# 全量加固（字符串加密 + 资源混淆 + DEX 壳）
./gradlew :app:assembleRelease \
  -PenableStringFog=true \
  -PenableResObf=true \
  -PenableDexShell=true

# 字符串加密指定密钥
./gradlew :app:assembleRelease -PenableStringFog=true -PstringFogKey=4660

# 关闭全部构建期加固的基线包
./gradlew :app:assembleRelease -PdisableHardening=true

# 开启 PLT/GOT 检测（默认关闭）
./gradlew :app:assembleRelease -PenablePltCheck=true
```

- `:security` 是对外交付库，公开 API 基线为 `security/api/security.api`：破坏性改动使用 `./gradlew :security:apiDump` 更新，门禁用 `:security:apiCheck`。
- 壳类产物的结构、启动日志、进程存活与“无 `check hit`”由 `scripts/verify-shell-apk.sh` 校验；矩阵工作流 `security-matrix` 使用带加固开关的产物运行同一脚本。
- 常规 release 产物为 `app-release.apk`；开资源混淆为 `app-release-resobf.apk`；开 DEX 壳后只有 `app-release-shell.apk` 可发布。
- `minSdk` 为 26。安全库 native 库按 ABI 打包，so 需以 STORED 且页对齐（16KB 页设备要求）。

## 能力边界

1. 客户端加固只提高静态分析、改包和动态调试成本，不替代服务端鉴权、密钥管理与风控分级。
2. 无 DEX 壳时业务 dex 可被 `jadx`/`apktool` 静态读取；有壳时只能看到壳 dex 与密文载荷；内存 dump（root + ptrace）仍可还原业务 dex，`PR_SET_DUMPABLE=0` 与禁 core dump 只限制非 root/同 uid 读取。
3. 签名摘要以明文存在 so 中，可被改写后重打包；native 守护轮询间隔 5s，替换后最多约 5s 窗口（启动时首次检查立即执行）。
4. GOT/PLT 检测默认关闭；逐页 CRC 不覆盖 `.data`/`.got`；RWX 检测只覆盖未恢复权限的 hook；方法入口完整性检测（Hook 检测第二期）未实现。
5. `ROOT_APP_PACKAGES` 中的 Root 管理器包名在 Android 11+ 未声明 `<queries>` 时不可见；manifest 仅声明 Xposed / LSPosed 两个包用于 Hook 框架判定，su 文件与 maps 检测不受影响；不读取应用列表、不采集应用标识。
6. `/data/local/tmp` 在 Android 10+ 不可列目录，落地文件检测只按精确文件名 `access()` 探测。
7. 设备上的 `ApplicationExitInfo`/hook 注入等系统能力随 Android 版本与厂商 ROM 变化，升级后需复验。
8. 本地数据除上述字段外均为私有目录明文；assets 未加密（release 仅含少量 HTML/JS，素材走网络）。

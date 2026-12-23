# DEX 壳交付与运维说明

面向发布与排障：说明 DEX 壳（H6）的产物选择、构建链路、运行时校验、上线检查、回滚、排障、崩溃还原与维护约束。加固能力总览见 [`hardening-capabilities.md`](./hardening-capabilities.md)。

## 一、能力与边界

| 攻击动作 | 无壳 | 有壳 |
|---|---|---|
| `jadx` / `apktool d` 读业务代码 | 直接可读 | 仅能看到壳 dex 与密文载荷 |
| `apktool b` 改包再分发 | 成本低 | 需先逆向壳并重新打包 |
| 批量扫描字符串/URL/SDK | 命中 | 随业务 dex 进入加密载荷 |
| 内存 dump（Frida / BlackDex） | — | 仍可还原，壳只提高静态分析成本 |
| native so 分析 | — | 不受壳保护（由 H3 的 CRC/特征下沉覆盖） |
| 服务端信任 | 无变化 | 鉴权与风控仍在服务端 |

- 壳依赖 hidden API 反射（`LoadedApk.mClassLoader`、`mApplication`、`ActivityThread.mInitialApplication`）；Android 大版本升级需复验。
- 壳与安全库是两层：壳负责业务 dex 不可静态读取；`:security` 负责运行时自查（签名、完整性、环境）。

## 二、开关与产物

所有命令在仓库根目录执行，release 产物位于 `app/build/outputs/apk/release/`。

| 场景 | 命令 | 产物 | 可发布 |
|---|---|---|---|
| 常规 release | `./gradlew :app:assembleRelease` | `app-release.apk` | 是 |
| 仅字符串加密 | `./gradlew :app:assembleRelease -PenableStringFog=true` | `app-release.apk` | 是 |
| 仅资源混淆 | `./gradlew :app:assembleRelease -PenableResObf=true` | `app-release-resobf.apk` | 是 |
| 仅打壳 | `./gradlew :app:assembleRelease -PenableDexShell=true` | `app-release-shell.apk` | 是（只发它） |
| 壳 + 资源混淆 | `./gradlew :app:assembleRelease -PenableDexShell=true -PenableResObf=true` | `app-release-shell.apk` | 是（只发它） |
| 三项全开（CI 配置） | `./gradlew :app:assembleRelease -PenableStringFog=true -PenableResObf=true -PenableDexShell=true` | `app-release-shell.apk` | 是（只发它） |

完整加固构建：

```bash
./gradlew :app:assembleRelease \
  -PbuildId="$(git rev-parse HEAD)" \
  -PenableStringFog=true \
  -PenableResObf=true \
  -PenableDexShell=true

ls -l app/build/outputs/apk/release/app-release-shell.apk
```

需要干净产物（改过壳代码或怀疑增量缓存）时加 `clean`；壳相关缓存异常时可清理：

```bash
./gradlew clean :app:assembleRelease \
  -PenableStringFog=true -PenableResObf=true -PenableDexShell=true

rm -rf app/.cxx app/build/generated/shell
./gradlew :app:assembleRelease -PenableDexShell=true
```

参数：

| 参数 | 作用 | 默认 |
|---|---|---|
| `-PbuildId=<标识>` | 写入 `BuildConfig.BUILD_ID`，并用于 mapping 归档与崩溃还原 | `local`（不可用于正式还原） |
| `-PstringFogKey=<int>` | 字符串加密密钥，同一次构建所有类共用；只接受十进制（`0x1234` 写 `4660`）；非法值构建失败 | `0x5A3C` |
| `-PdisableHardening=true` | 关闭全部构建期加固项，用于基线定位 | 关闭 |

签名摘要（H1）无开关：构建期由 `keystore.properties` 计算并经 CMake 编译进 `libappsecurity.so`（`SEC_EXPECTED_SIG_SHA256`），release 恒开。

**开壳后 `app-release.apk` 与 `app-release-resobf.apk` 不可发布**：其 manifest 已指向 `StubApplication`，但不含壳 dex，安装后无法启动；带 `-PenableDexShell` 时唯一有效产物是 `app-release-shell.apk`。

CI：`.github/workflows/release-weekly.yml` 开启三项加固开关并注入 `-PbuildId=${GITHUB_SHA}`，上传 `app-release-shell.apk` 与 mapping 归档；上传前校验载荷存在、业务 dex 已抽走、资源短路径生效、签名与对齐；mapping 归档名为 `r8-mapping-<versionName>-<github.sha>`，保留 90 天。

## 三、构建图

```text
:shell:assembleRelease            （纯 Java 壳模块，零依赖）
        │
        ▼
:app:generateShellDex             d8 → shell.dex（+ 打印 CRC）
        │                          ↑ preReleaseBuild / buildCMakeRelease 依赖它
        ▼
:app:packageRelease               app-release.apk（manifest 指向 StubApplication）
        │
        ├──(可选) :app:obfuscateReleaseResources   aapt2 路径缩短 + 重签 → app-release-resobf.apk
        │
        ▼
:app:packShellRelease             载荷加密 + 换壳 dex + 对齐 + 重签 → app-release-shell.apk
```

约束：

1. 壳 dex 生成必须先于 native 编译（CRC 是编译期常量），再先于打包；
2. 资源混淆与打壳串行，打壳消费 resobf 产物，不能并行处理同一个 `app-release.apk`；
3. 修改 `:shell` 代码后 CRC 由 `generateShellDex` 自动重算；
4. native 位于 `:security/src/main/cpp`，so 名与 CMake 配置见 `security/build.gradle.kts`。

## 四、运行时链路与三重校验

```text
系统实例化 StubApplication（壳 dex）
  └─ attachBaseContext
       ├─ 读 assets/payload/dex-*.bin
       ├─ 校验 payload 整体 SHA-256（对应 assets/payload/sum.txt）       ← 校验 1
       ├─ 建 InMemoryDexClassLoader（先 XOR 还原，再 inflate）
       ├─ 校验自身 classes.dex 的 CRC32（期望值在 assets/payload/shell.txt） ← 校验 2
       ├─ 反射替换 LoadedApk.mClassLoader
       ├─ 用 payload loader 实例化真实 Application
       ├─ 替换 LoadedApk.mApplication / ActivityThread.mInitialApplication
       └─ 调用真实 Application.attachBaseContext
  └─ onCreate
       ├─ 再替换一次 application 引用（系统会覆盖一次）
       └─ 调用真实 Application.onCreate（Hilt 组件在此创建）
```

| 校验 | 失败日志 | 语义 |
|---|---|---|
| payload 摘要 | `DexShell: payload sum mismatch: payload modified` | payload 被替换 → 不加载 |
| 壳 dex CRC | `FragmjectSecurity: shell dex crc mismatch: actual=… expected=…` | 壳代码被替换 → 不加载 |
| APK 签名（H1） | `AppSecurity: security check hit: APK 签名异常` | 整包被重签 → 1.2s 后终止 |

## 五、上线检查清单

```bash
BT=$(ls -d "${ANDROID_HOME:-$HOME/Library/Android/sdk}"/build-tools/* | sort -V | tail -1)
APK=app/build/outputs/apk/release/app-release-shell.apk
```

1. **产物正确**：`ls -l "$APK"` 存在，且只上传它；
2. **结构正确**：`unzip -l "$APK" | grep -E " classes\\.dex|assets/payload"`；`classes.dex` 约 10 KB 量级，存在 `assets/payload/dex-*.bin` 与 `sum.txt`；
3. **签名正确**：`"$BT/apksigner" verify --print-certs "$APK" | grep "SHA-256 digest"`，与 H1 期望摘要一致；
4. **对齐正确**（16KB 页设备要求）：`"$BT/zipalign" -c -P 16 4 "$APK" && echo align-ok`；
5. **无业务明文**（抽查）：`unzip -p "$APK" assets/payload/dex-0.bin | strings | grep -c wanandroid` 期望为 `0`；
6. **装机启动**：
   ```bash
   adb install -r "$APK"
   adb logcat -c && adb shell am start -n com.miaowmiaow.fragment.project/com.miaowmiaow.app.MainActivity
   adb logcat -d -s DexShell:V FragmjectSecurity:V
   # 期望：shell dex check ok / payload sum ok (N chunks) / registered 16 methods
   ```
7. **业务冒烟**：首页列表与分页、登录与自动登录、收藏、搜索历史、WebView 详情、扫码、图片编辑、深链跳转；
8. **体积与启动预算**：壳包体积增量 < 1 MB、冷启动增量 < 150 ms；
9. **归档**：同 buildId 归档 `mapping.txt`、`mapping-meta.json` 与壳包；崩溃还原方式见第八节。

## 六、回滚

| 场景 | 做法 |
|---|---|
| 线上包异常 | 用同一套代码去掉 `-PenableDexShell` 重新出常规包，同签名覆盖安装；用户数据保留 |
| 临时关闭 | 不传 `-PenableDexShell` 出普通 release；壳逻辑不参与运行 |
| 壳包内逻辑错误 | 回滚到上一常规包，不在壳包内 patch |

壳包与常规包签名相同，可互相覆盖升级；两者 dex 结构不同，不要混用热修复方案。回滚包同样必须显式传唯一 `-PbuildId` 并归档对应 mapping，否则崩溃栈无法还原。

## 七、排障手册

| 日志 / 现象 | 原因 | 处理 |
|---|---|---|
| `payload sum mismatch: payload modified` | payload 被替换或打包不一致 | 重新出包；检查是否有其他任务改过 `assets/payload` |
| `shell dex crc mismatch: actual=… expected=…` | 壳 dex 被替换，或 `shell.txt` 与打包 dex 非一次生成 | 删除 `app/build/generated/shell` 重新构建 |
| `no shell.txt, shell dex check skipped` | 打包任务未写入壳清单 | 重新出包；确认 `packShellRelease` 已执行 |
| `JNI_OnLoad: RegisterNatives failed` | R8 裁掉了只在 native 侧按名注册的方法 | 检查 `:security/consumer-rules.pro` 中 `-keepclassmembers … SecurityNative { native <methods>; }` |
| `load appsecurity failed, fallback to JVM checks` | so 不在预期路径 | 检查 APK 内 `lib/<abi>/libappsecurity.so` 是否存在且为 STORED；壳包内应由 `nativeLibraryDir` + APK 内路径双兜底加载 |
| `Module with the Main dispatcher is missing` | `InMemoryDexClassLoader` 的 parent 用了 `systemClassLoader` | parent 必须是系统原本的 `PathClassLoader`（提供 `META-INF/services`） |
| `Hilt Activity must be attached to an @HiltAndroidApp Application` | `mInitialApplication` 在 `makeApplication` 后被系统覆盖 | 检查 `StubApplication.onCreate` 的二次替换逻辑 |
| 启动直接 `ClassNotFoundException: com.google.mlkit…` | 壳安装失败后进程继续运行（fail-closed 表现） | 查看更早的 `shell install failed` 真实原因 |
| `security check hit: 生产包被标记为可调试（疑似改包）` | 生产包 manifest 被加了 `android:debuggable="true"` | 安全库判定为改包并终止；确认包来源 |
| `native kill failed, fallback to Process.killProcess` | JNI `killSelf` 抛异常（so 被替换/方法被裁剪） | Java 兜底仍终止进程；排查 so 完整性 |
| `E LoadedApk: Unable to instantiate appComponentFactory`（非致命） | 壳包 manifest 仍带 `android:appComponentFactory` | `ShellManifest` 打包时会剔除；正常不应出现，出现时检查构建日志的 `manifest 未改写` 告警与是否为旧包 |
| 启动后无防护日志 | debug 包不安装安全守卫 | debug 包正常行为 |

常用命令：

```bash
adb logcat -d -s DexShell:V FragmjectSecurity:V AppSecurity:E
adb logcat -d -b crash | head -40
adb shell pidof com.miaowmiaow.fragment.project
```

## 八、崩溃栈还原（壳包与常规包通用）

壳包内业务代码由 R8 混淆，栈中的混淆名需要配合同一次构建的 mapping 还原。

### 8.1 从 logcat 栈还原

```bash
# 1) 抓崩溃栈（壳包使用 -b crash）
adb logcat -d -b crash > app/build/outputs/crash/stack.txt

# 2) 还原（mapping 与崩溃包必须是同一次构建）
./gradlew :app:retraceReleaseCrash

# 3) 输出：app/build/outputs/retrace/release-retraced.txt
```

- mapping 对应关系：壳包的业务 dex 就是 R8 输出（只是被加密搬运），`outputs/mapping/release/mapping.txt` 直接适用，不需要额外壳 mapping。
- 壳自身帧：`com.miaowmiaow.shell.StubApplication` 不参与 R8，栈里本身可读。
- 自定义栈文件：`-Pstack=/tmp/other.txt`。
- 还原为空：说明栈中类名不来自这份 mapping，核对版本后重试。

### 8.2 从本地诊断 JSON 还原

应用本地崩溃日志可在「设置 → 诊断与崩溃日志」预览后保存为 JSON（含脱敏堆栈与 `app.buildId`）。还原前必须取得同一次构建归档的 mapping：

```bash
# 1) 归档 mapping（CI 或手工发布都必须显式传 buildId；不能是 local）
./gradlew :app:archiveReleaseMapping \
  -PbuildId=<与崩溃信封一致的 buildId> \
  -PmappingArchiveDir=/path/to/private/mapping/archive
# 产物：mapping-<versionName>-<versionCode>-<buildId>.txt 与同名 .meta.json

# 2) 还原诊断 JSON（自动读取 mapping 旁同名 .meta.json 校验 buildId）
./gradlew :app:retraceCrashReport \
  -Preport=/path/to/fragmject-crash-xxx.json \
  -Pmapping=/path/to/private/mapping/archive/mapping-<versionName>-<versionCode>-<buildId>.txt

# 3) 输出：app/build/outputs/retrace/report-retraced.txt
```

- CI（`release-weekly.yml`）自动注入 `-PbuildId=${GITHUB_SHA}` 并归档 mapping；本地或其他渠道正式发布必须手工传唯一 `buildId` 并执行同一归档任务。
- 归档目录必须私有、受控、按版本可检索，保留不少于 90 天；mapping 不放进 APK、不提交公开仓库、不发公共 issue。
- mapping 没有 `.meta.json` 时只告警、不自动校验；优先使用归档产物或显式 `-PmappingMeta=<meta.json>`。
- 报告没有可还原堆栈/轨迹时任务失败，不产出空还原；终端用户只需在 issue 提供 `versionName`、`buildId` 与诊断文本或 JSON，不接触 mapping。

实现位置：`build-logic/.../FragmjectCrashRetrace.kt` 与 `FragmjectCrashReportRetrace.kt`，调用 build-tools 自带的 `d8.jar` 内 `com.android.tools.r8.retrace.Retrace`。

## 九、维护约束

1. 升级 AGP / R8 / aapt2 后必须重跑打壳构建与装机冒烟；`security-matrix` 使用带加固开关的产物运行 `scripts/verify-shell-apk.sh`。
2. keep 规则分两处：安全库在 `:security/consumer-rules.pro`；App 侧只保留 `-keepclassmembers class * extends android.app.Application { <init>(); }`（壳反射实例化真实 Application）。
3. `:shell` 必须保持纯 Java、零依赖；`:app` 不得依赖 `:shell`（壳类进入业务 dex 会使壳失效）。
4. `minSdk` 必须 ≥ 26（`InMemoryDexClassLoader`）。
5. so 必须以 STORED 打包且页对齐，否则可能安装失败或加载失败（16KB 页设备要求 16KB 对齐）。
6. 载荷顺序固定为 **deflate → XOR → STORED**，避免先 XOR 导致高熵不可压缩。
7. debug 包不安装安全守卫（`FragmjectApplication.attachBaseContext` 在 `BuildConfig.DEBUG` 时直接返回）；release 中被改为 `debuggable=true` 会按改包阻断。
8. 安全日志 TAG 为 `AppSecurity`；`AppSecurityGuard` 不是当前输出。
9. 载荷编解码唯一实现为 `shell/src/main/java/com/miaowmiaow/shell/ShellCodec.java`；修改它或 `ShellPayload` 必须运行 `:build-logic:convention:test` 中的 `ShellCodecParityTest`。
10. `generateShellDex` 只输出 `shell.dex`；壳 dex CRC 清单由 `assets/payload/shell.txt` 承载（`StubApplication.verifyShellDex`）。
11. 壳包 manifest 由 `ShellManifest` 在打包时删除 `android:appComponentFactory`；修改 `ShellManifest` 或升级 AGP/androidx 后运行 `:build-logic:convention:test --tests "*ShellManifest*"`，并用 `aapt2 dump xmltree --file AndroidManifest.xml app-release-shell.apk | grep appComponentFactory` 确认输出为空。`manifest 未改写` 是告警而非失败，出现时必须排查。

## 十、已知限制

1. 挡不住内存 dump（root + ptrace 可直接还原解密后的 dex）；`PR_SET_DUMPABLE=0` 与禁 core dump 只限制非 root/同 uid 读取与崩溃转储。
2. 壳包崩溃栈需要同次构建的 mapping 还原；mapping 缺失或 buildId 不匹配时无法还原。
3. 载荷一次性全解；dex 超 20 MB 需改为按需加载。
4. 依赖 hidden API，Android 大版本升级需复验。
5. 不构成安全边界：服务端校验不可省。
6. 壳包不含 `android:appComponentFactory`，失去 `androidx.core` 的 `CompatWrapped` 包装能力（本项目无实现方，常规包不受影响）。
7. 壳与安全库互不替代：壳负责业务 dex 不可静态读，安全库负责运行时自查；两者都不能阻止内存 dump。

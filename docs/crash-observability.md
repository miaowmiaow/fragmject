# 崩溃可观测性能力说明

应用提供无第三方 SDK 的本地崩溃诊断能力：捕获 Java 未捕获异常与 Android 11+ 系统异常退出信息，脱敏后保存在应用私有目录，并在设置页提供预览、复制、分享与导出。崩溃日志不会自动上传；分享到 GitHub issue 由用户主动发起，通过系统浏览器打开公开页面。

## 能力

- **Java 崩溃捕获**：任意线程的未捕获异常；debug 与 release 均启用，记录后继续交给原异常处理器。
- **系统退出补盲（API 30+）**：采集本应用进程的 `REASON_CRASH`、`REASON_CRASH_NATIVE`、`REASON_ANR`；API 31+ 额外提取系统退出轨迹中的可读文本片段。
- **本地诊断页**：设置 → 诊断与崩溃日志；可查看条数/占用/列表、预览完整脱敏内容、关闭或开启本地保存、清除全部日志、保存 JSON、复制并通过系统浏览器打开 GitHub Issues、调用系统分享。
- **离线还原**：崩溃信封携带 `buildId`；提供 mapping 归档、诊断 JSON 还原任务，以及 debug 专用崩溃探针。

## 模块与入口

| 模块/文件 | 职责 |
|---|---|
| `:core:diagnostics` | 无 Hilt、无网络、无 Room 的进程级引擎：`CrashBootstrap` 安装、`CrashDiagnostics` 编排、`CrashFileStore` 存储、`CrashRedactor` 脱敏、`CrashJsonCodec` 编解码、`CrashEnvelopeEncoder` 超限收缩、`ExitInfoSource`/`ExitInfoCollector`/`ExitInfoMapper`/`ExitTraceSanitizer` 系统退出采集、`CrashUncaughtExceptionHandler` 链式委派 |
| `:core:domain` | `DiagnosticsRepository` 端口与 `DiagnosticsState`、`DiagnosticsLog`、`DiagnosticsLogDetail` 模型（无 Android 依赖） |
| `:core:data-repository` | `DiagnosticsRepositoryImpl`：IO 调度、领域模型映射、开关/清除/详情读取 |
| `:app` | `FragmjectApplication.attachBaseContext` 早期安装捕获；`AppDiagnostics` 首次前台可见后延迟 2s 在后台单线程执行维护；`BuildConfig.BUILD_ID` 注入 |
| `:feature:user:impl` | `DiagnosticsScreen`、`DiagnosticsViewModel`、`DiagnosticsPreviewDialog`、设置入口、`DiagnosticsNavKey` |
| `build-logic` | `archiveReleaseMapping`、`retraceCrashReport`；与 `retraceReleaseCrash` 共用 `runR8Retrace` |
| debug 源集 | `CrashProbeActivity`（仅 debug，`exported=true`），用于触发验证场景 |

## 采集与维护流程

1. `Application.attachBaseContext` 中 `super` 之后、`SecurityGuard.install` 之前调用 `CrashBootstrap.install(...)`；只在首次缺少状态文件时写入基线，不扫描目录、不联网。
2. 崩溃发生时，处理器在崩溃线程上有界同步写入本地 JSON（含脱敏与大小上限），随后在 `finally` 中调用原处理器；记录侧的异常全部吞掉，不影响原崩溃链和系统终止流程。
3. 下次启动后，首次 Activity `onResumed` 后延迟 2s，在后台执行 `runDeferredMaintenance()`：处理关闭/重开残留、按配额与 TTL 淘汰、清理过期临时文件、扫描 API 30+ 系统退出信息并去重。
4. 诊断页通过 `DiagnosticsRepository` 读取摘要或详情；所有离开应用的出口均由用户主动触发。

## 本地存储与格式

目录：`noBackupFilesDir/diagnostics/`

- `crashes/crash-<capturedAt>-<pid>-<crashId>.json`：单条崩溃信封，UTF-8 JSON，`schema=1`。
- `state.properties`：`last_scan_at`、`capture_resumed_at`。
- `capture.disabled`：关闭本地保存的 marker；存在即停止写入（handler 只检查文件是否存在）。
- `cleanup.pending`：关闭/重开被打断时的清理标志，下次启动或重新开启前执行清理。

信封字段：

```text
schema, crashId, capturedAt, source, kind,
app { versionName, versionCode, buildType, buildId },
device { manufacturer, model, sdkInt, abis },
process { name, pid, threadName, threadId, foreground },
exception { class, message, stack } | exitInfo { reason, status, description, timestamp, trace }
```

`crashId` 每次随机生成，不是设备或安装标识。

脱敏与配额：

- URL 去除 query/fragment；凭据键值、JSON 敏感键、Bearer 替换为 `<redacted>`；绝对路径 → `<path>`；邮箱/手机号 → `<email>`/`<phone>`；按 UTF-8 字节截断。
- message ≤ 4 KiB、stack ≤ 64 KiB、exit trace ≤ 64 KiB、单文件 ≤ 128 KiB；编码超限时逐级收缩堆栈/轨迹，或丢弃自由文本。
- 最多保留 30 条、总计 2 MiB、14 天；`*.tmp` 超过 1 小时在启动维护时清理。
- 临时文件 + `fsync` + 原子重命名写盘；崩溃写不持有清理/状态锁，唯一文件名避免并发冲突。
- 不采集完整 logcat、请求/响应体、截图、页面内容、账号/Cookie/Token、设备标识、安全检测结果或 `SecurityGuard` 事件；不查询安全模块状态。

系统退出信息规则：

- 只接收 `max(last_scan_at, capture_resumed_at)` 之后产生、且进程名匹配本进程的记录。
- `REASON_CRASH → JAVA`、`REASON_CRASH_NATIVE → NATIVE`、`REASON_ANR → ANR`；`SIGNALED`、`LOW_MEMORY`、`USER_REQUESTED`、`EXIT_SELF`、`DEPENDENCY_DIED` 等忽略。
- 与 Java 处理器记录按 `pid` + ±10 秒窗口关联；命中时不新增 ExitInfo 条目，避免同一次崩溃重复记录。
- `getTraceInputStream()` 是 protobuf 二进制；`ExitTraceSanitizer` 只提取长度 ≥4 的可打印 ASCII 片段，缺失时 `trace` 为 `null`，仅保留退出元数据。

## 本地保存开关、清除与分享

- **关闭“保存崩溃日志”**：先写 `capture.disabled`，置 `cleanup.pending`，再删除崩溃文件与状态；关闭期间 Java 处理器不写盘、系统退出信息不采集，重启只清理不采集。
- **重新开启**：先清理关闭期间残留（包括关闭瞬间在途写入的文件），移除 marker，以当前时间重建 `last_scan_at` 与 `capture_resumed_at` 基线；不补录关闭期间发生的崩溃或系统退出信息。
- **清除全部本地日志**：删除崩溃文件并将 `last_scan_at` 推进到当前时间，保留捕获开关与 `capture_resumed_at`，避免已清除的退出信息被再次采集。
- “清除缓存”不影响诊断目录；退出登录不清诊断日志。
- 分享前必须展示完整脱敏预览与公开提示，提供三个出口：
  - **复制并打开 GitHub Issues**：写入剪贴板，通过系统浏览器 `ACTION_VIEW` 打开 `https://github.com/miaowmiaow/fragmject/issues`；不调用 GitHub API、不内嵌 token、不把诊断内容拼进 URL；无可用浏览器时提示手动访问。
  - **系统分享文本**：`ACTION_SEND` + `text/plain`。
  - **保存诊断文件（JSON）**：系统 `CreateDocument("application/json")`，输出 `fragmject-crash-...json`，可用于离线还原。
- 打开 GitHub 需要设备能访问 `github.com`，页面由系统浏览器加载。

## 构建标识、mapping 归档与还原

- `app/build.gradle.kts` 将 `-PbuildId` 写入 `BuildConfig.BUILD_ID`，缺省为 `local`（仅本地调试，不用于正式还原）；CI 传 `GITHUB_SHA`。
- 归档 release mapping（CI 与手工发布共用）：

```bash
./gradlew :app:archiveReleaseMapping \
  -PbuildId=<唯一标识> \
  [-PmappingArchiveDir=/path/to/private/archive]
```

输出到 `app/build/outputs/mapping/archive/` 或指定目录：

- `mapping-<versionName>-<versionCode>-<buildId>.txt`
- `mapping-<versionName>-<versionCode>-<buildId>.meta.json`（schema、版本、buildId、mapping 文件名/大小/SHA-256）

任务要求 mapping 已存在；`buildId` 为空或 `local`、参数含非法字符时直接失败。归档目录需私有受控、按版本可检索并保留至少 90 天；mapping 不放进 APK、不提交公开仓库、不发到公共 issue。

CI：`.github/workflows/release-weekly.yml` 以 `-PbuildId=${GITHUB_SHA}` 构建 release，执行 `archiveReleaseMapping`，归档 artifact `r8-mapping-<versionName>-<github.sha>`，保留 90 天。其他正式发布渠道需按相同 buildId 和命名手工归档。

从诊断 JSON 还原：

```bash
./gradlew :app:retraceCrashReport \
  -Preport=/path/to/fragmject-crash-xxx.json \
  [-Pmapping=/path/to/mapping-....txt] \
  [-PmappingMeta=/path/to/mapping-....meta.json]
```

- 默认读取 `app/build/outputs/crash/report.json`，输出 `app/build/outputs/retrace/report-retraced.txt`；优先还原 `exception.stack`，没有时使用 `exitInfo.trace`。
- mapping 旁存在同名 `.meta.json`（或显式 `-PmappingMeta`）时，校验报告 `app.buildId` 与 mapping `buildId`，不一致直接失败；无元数据时告警并要求人工确认同次构建。
- 旧入口 `retraceReleaseCrash`（logcat 栈文本）保持可用。

## debug 崩溃探针

`CrashProbeActivity` 仅存在于 debug 源集（`com.example.fragmject.app.devtools.CrashProbeActivity`，debug manifest `exported=true`），不进入 release。

```bash
PKG=com.example.fragment.project
PROBE=$PKG/com.example.fragmject.app.devtools.CrashProbeActivity

adb shell am start -n $PROBE --es action crash             # 主线程 Java 崩溃（含合成脱敏样例）
adb shell am start -n $PROBE --es action background_crash  # 后台线程 Java 崩溃
adb shell am start -n $PROBE --es action disable           # 关闭本地保存并删除日志
adb shell am start -n $PROBE --es action enable            # 重新开启（先清理残留、重建基线）
adb shell am start -n $PROBE --es action clear             # 清除全部本地日志
```

直接查看本机文件：

```bash
adb shell run-as $PKG ls -la no_backup/diagnostics no_backup/diagnostics/crashes
adb shell run-as $PKG cat no_backup/diagnostics/crashes/<file>.json
```

## 能力边界

- 崩溃日志不自动上传，当前没有上传接口、端点配置或上传开关；只会由用户在诊断页主动分享或保存。
- Android 10 及以下没有 `ApplicationExitInfo`，仅支持 Java 未捕获异常捕获。
- 不可捕获的进程终止：`SIGKILL`、系统强杀、OOM killer、用户强停；Dex 壳 `StubApplication` 在真实 Application 安装前的启动崩溃、处理器安装前的崩溃也无法保证捕获。
- ANR 仅记录系统退出元数据与可提取的轨迹片段，不保证完整 ANR 堆栈；ExitInfo 轨迹不解析 protobuf/tombstone，不做 native 符号化。
- 本地日志为应用私有目录明文文件（不参与备份）；设备被 root/取证时仍可能被读取。自由文本中的业务上下文无法保证 100% 脱敏，分享前必须由用户预览确认。
- 隐私政策见 `feature/user/impl/src/main/assets/html/privacy_policy.html`，能力变化时需同步更新。

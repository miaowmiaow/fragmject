package com.miaowmiaow.convention.shell

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.register
import org.gradle.process.ExecOperations
import java.io.File
import javax.inject.Inject
import com.miaowmiaow.convention.alignAndSignApk
import com.miaowmiaow.convention.androidSdkDirectory
import com.miaowmiaow.convention.policy.HardeningPolicy
import com.miaowmiaow.convention.readSigningConfig
import com.miaowmiaow.convention.resolveBuildToolsDir
import com.miaowmiaow.convention.runTool

/**
 * 资源混淆（H4）：对最终 release APK 做 `aapt2 optimize --shorten-resource-paths`。
 *
 * ============================ 为什么放在「构建后处理」 ============================
 * 官方 `AndResGuard` 已归档，社区 fork 只适配到 AGP 8；AGP 9 又把任务访问 API 收掉了大半。
 * 与其 fork 一个插件跟着 AGP 版本走，不如用 AAPT2 自带的能力对**产物**做一次处理：
 * - 不依赖 AGP 内部 API，AGP 10 也不会失效；
 * - 只改 `resources.arsc` 里的路径（`res/drawable-xhdpi/abc.png` → `res/Dg`），
 *   资源 ID 与资源名不变，代码里的 `R.xxx` 不受影响；
 * - 代价是必须重新签名（这一步天然与 H1 的签名校验联动）。
 *
 * ============================ 只对 APK 生效 ============================
 * 国内商店接受 APK；AAB 需先 bundletool 出 APK 才能处理，本项目不发布 AAB。
 *
 * ============================ 开关 ============================
 * `-PenableResObf=true` 时注册；默认关闭，未开启时完全不产生额外任务。
 * `-PdisableHardening=true` 会强制关闭（见 [HardeningPolicy]）。
 */
internal fun Project.configureResourceObfuscation() {
    val enabled = HardeningPolicy.enabled(this, PROP_ENABLE_RES_OBF, default = false)
    if (!enabled) return

    val sdkDirectory = androidSdkDirectory()

    val baseDir = projectDir.absolutePath
    val signingProperties = rootProject.layout.projectDirectory.file("keystore.properties")
    val releaseApk = layout.buildDirectory.file("outputs/apk/release/app-release.apk")
    val obfApk = layout.buildDirectory.file("outputs/apk/release/app-release-resobf.apk")

    val obfTask = tasks.register<ObfuscateResourcesTask>("obfuscateReleaseResources") {
        group = "build"
        description = "缩短 release APK 的资源路径并重签名（H4）"
        inputApk.set(releaseApk)
        buildToolsRoot.set(sdkDirectory.map { it.dir("build-tools") })
        signingPropertiesFile.set(signingProperties)
        signingBaseDir.set(baseDir)
        outputApk.set(obfApk)
    }

    // packageRelease 产出 apk 之后才能处理；assembleRelease 完成后自动带上该任务
    obfTask.configure { dependsOn(tasks.named("packageRelease")) }
    tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(obfTask) }
}

/** 开关名：`-PenableResObf=true`。 */
private const val PROP_ENABLE_RES_OBF = "enableResObf"

/**
 * 对 APK 执行：aapt2 optimize（缩短资源路径）→ zipalign → apksigner 重签。
 *
 * 三步都不可省：
 * - `aapt2 optimize` 输出的包未对齐、且原有签名已失效；
 * - `zipalign -P 16 -f 4` 保证 4 字节对齐与 16KB so 页对齐（`-P` 与 `-p` 不能同用）；
 * - 重签必须用**发布证书**，否则 H1 的签名校验会把自己的产物判成改包。
 */
abstract class ObfuscateResourcesTask : DefaultTask() {

    @get:InputFile
    abstract val inputApk: RegularFileProperty

    /** SDK 的 `build-tools` 根目录（取其中最高版本）。 */
    @get:InputDirectory
    abstract val buildToolsRoot: DirectoryProperty

    /** `keystore.properties`：与 release signingConfig 同源，避免出现第二份签名配置。 */
    @get:InputFile
    abstract val signingPropertiesFile: RegularFileProperty

    /** `storeFile` 在 keystore.properties 里是相对 app 模块的路径，需要基准目录解析。 */
    @get:Input
    abstract val signingBaseDir: Property<String>

    @get:OutputFile
    abstract val outputApk: RegularFileProperty

    @get:Inject
    abstract val exec: ExecOperations

    @TaskAction
    fun run() {
        val tools = resolveBuildTools()
        val work = temporaryDir.apply { deleteRecursively(); mkdirs() }

        val base = File(work, "base.apk")
        inputApk.get().asFile.copyTo(base, overwrite = true)

        val optimized = File(work, "optimized.apk")
        val shorteningMap = File(work, "resource-paths.map")
        exec.runTool(
            tools, "aapt2", "optimize", "--shorten-resource-paths",
            "--resource-path-shortening-map", shorteningMap.absolutePath,
            "-o", optimized.absolutePath, base.absolutePath,
        )
        val signing = readSigningConfig(
            signingPropertiesFile.get().asFile,
            signingBaseDir.get(),
            "资源混淆重签需要发布证书",
        )
        val signed = exec.alignAndSignApk(tools, optimized, work, signing)
        val output = outputApk.get().asFile
        output.parentFile?.mkdirs()
        signed.copyTo(output, overwrite = true)
        logger.lifecycle("资源混淆完成：${output.absolutePath}（${output.length() / 1024} KB）")
    }

    private fun resolveBuildTools(): File =
        resolveBuildToolsDir(
            buildToolsRoot.get().asFile,
            "aapt2",
            "aapt2 / zipalign / apksigner",
        )
}
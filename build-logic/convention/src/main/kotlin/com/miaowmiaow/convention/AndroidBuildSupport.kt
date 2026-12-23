package com.miaowmiaow.convention

import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.process.ExecOperations
import java.io.File
import java.util.Properties

internal data class SigningConfig(
    val storeFile: String,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
)

internal fun readSigningConfig(
    propertiesFile: File,
    baseDir: String,
    missingMessage: String,
): SigningConfig {
    check(propertiesFile.exists()) { "缺少 ${propertiesFile.absolutePath}：$missingMessage" }
    val props = Properties().apply { propertiesFile.inputStream().use { load(it) } }
    val storePath = props.getProperty("storeFile") ?: error("keystore.properties 缺少 storeFile")
    val store = File(baseDir).resolve(storePath).canonicalFile
    check(store.exists()) { "找不到 keystore：${store.absolutePath}" }
    return SigningConfig(
        storeFile = store.absolutePath,
        storePassword = props.getProperty("storePassword").orEmpty(),
        keyAlias = props.getProperty("keyAlias").orEmpty(),
        keyPassword = props.getProperty("keyPassword").orEmpty(),
    )
}

/** zipalign 的 16KB 页对齐（`-P 16`）要求的最低 build-tools 主版本。 */
private const val MIN_BUILD_TOOLS_MAJOR = 35

private data class BuildToolsVersion(val parts: List<Int>, val preRelease: String?)

private fun parseBuildToolsVersion(name: String): BuildToolsVersion? {
    val parts = name.substringBefore('-').split('.').map { it.toIntOrNull() ?: return null }
    if (parts.isEmpty()) return null
    val pre = name.substringAfter('-', missingDelimiterValue = "")
    return BuildToolsVersion(parts, pre.ifEmpty { null })
}

/** 语义化版本比较：拆分数字段；同号时预发布版（-rcN 等）排在正式版之前。 */
internal fun compareBuildToolsVersion(a: String, b: String): Int {
    val va = parseBuildToolsVersion(a) ?: return a.compareTo(b)
    val vb = parseBuildToolsVersion(b) ?: return a.compareTo(b)
    val maxLen = maxOf(va.parts.size, vb.parts.size)
    for (i in 0 until maxLen) {
        val cmp = va.parts.getOrElse(i) { 0 }.compareTo(vb.parts.getOrElse(i) { 0 })
        if (cmp != 0) return cmp
    }
    return when {
        va.preRelease == null && vb.preRelease == null -> 0
        va.preRelease == null -> 1
        vb.preRelease == null -> -1
        else -> va.preRelease.compareTo(vb.preRelease)
    }
}

internal fun resolveBuildToolsDir(buildToolsRoot: File, toolPath: String, requirement: String): File {
    val candidates = buildToolsRoot.listFiles()
        ?.filter { it.isDirectory && File(it, toolPath).exists() }
        .orEmpty()
    val best = candidates.maxWithOrNull { a, b -> compareBuildToolsVersion(a.name, b.name) }
        ?: error("未找到 build-tools（需要 $requirement）：$buildToolsRoot")
    val major = parseBuildToolsVersion(best.name)?.parts?.firstOrNull() ?: 0
    require(major >= MIN_BUILD_TOOLS_MAJOR) {
        "build-tools 版本过低（$best.name）：需要 ≥ $MIN_BUILD_TOOLS_MAJOR 以支持 zipalign -P 16"
    }
    return best
}

internal fun Project.androidSdkDirectory(): Provider<Directory> =
    extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
        .sdkComponents
        .sdkDirectory

internal fun ExecOperations.runTool(tools: File, tool: String, vararg args: String) {
    val executable = File(tools, tool)
    check(executable.exists()) { "找不到 $tool（${executable.absolutePath}）" }
    val stdout = java.io.ByteArrayOutputStream()
    val stderr = java.io.ByteArrayOutputStream()
    try {
        exec {
            commandLine(listOf(executable.absolutePath) + args)
            standardOutput = stdout
            errorOutput = stderr
        }
    } catch (e: Exception) {
        val safeArgs = redactToolArgs(args)
        val message = "命令执行失败：${executable.absolutePath} ${safeArgs.joinToString(" ")}"
        throw IllegalStateException("$message\n${stderr.toString(Charsets.UTF_8)}", e)
    }
}

/** 失败日志中隐藏密码参数（`--ks-pass` / `--key-pass` 的值与 `pass:` 前缀参数）。 */
private fun redactToolArgs(args: Array<out String>): List<String> {
    val result = ArrayList<String>(args.size)
    var redactNext = false
    for (arg in args) {
        when {
            redactNext -> {
                result += "***"
                redactNext = false
            }
            arg == "--ks-pass" || arg == "--key-pass" -> {
                result += arg
                redactNext = true
            }
            arg.startsWith("pass:") -> result += "pass:***"
            else -> result += arg
        }
    }
    return result
}

internal fun ExecOperations.alignAndSignApk(
    tools: File,
    unsignedApk: File,
    workDir: File,
    signing: SigningConfig,
): File {
    val aligned = File(workDir, "aligned.apk")
    // 16KB 页对齐：-P 16 与 -p 不能同时使用（zipalign 会以退出码 2 失败）
    runTool(tools, "zipalign", "-P", "16", "-f", "4", unsignedApk.absolutePath, aligned.absolutePath)
    val signed = File(workDir, "signed.apk")
    runTool(
        tools, "apksigner", "sign",
        "--ks", signing.storeFile,
        "--ks-pass", "pass:${signing.storePassword}",
        "--ks-key-alias", signing.keyAlias,
        "--key-pass", "pass:${signing.keyPassword}",
        "--out", signed.absolutePath, aligned.absolutePath,
    )
    return signed
}

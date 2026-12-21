package com.example.fragmject.convention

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

internal fun resolveBuildToolsDir(buildToolsRoot: File, toolPath: String, requirement: String): File =
    buildToolsRoot.listFiles()
        ?.filter { it.isDirectory && File(it, toolPath).exists() }
        ?.maxByOrNull { it.name }
        ?: error("未找到 build-tools（需要 $requirement）：$buildToolsRoot")

internal fun Project.androidSdkDirectory(): Provider<Directory> =
    extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
        .sdkComponents
        .sdkDirectory

internal fun ExecOperations.runTool(tools: File, tool: String, vararg args: String) {
    val executable = File(tools, tool)
    check(executable.exists()) { "找不到 $tool（${executable.absolutePath}）" }
    exec {
        commandLine(listOf(executable.absolutePath) + args)
        // 不把命令行写进日志：apksigner 的参数里带密码
        standardOutput = java.io.ByteArrayOutputStream()
        errorOutput = java.io.ByteArrayOutputStream()
    }
}

internal fun ExecOperations.alignAndSignApk(
    tools: File,
    unsignedApk: File,
    workDir: File,
    signing: SigningConfig,
): File {
    val aligned = File(workDir, "aligned.apk")
    runTool(tools, "zipalign", "-p", "-f", "4", unsignedApk.absolutePath, aligned.absolutePath)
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

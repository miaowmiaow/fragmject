package com.miaowmiaow.convention.retrace

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.inject.Inject

/**
 * 归档 release mapping 与构建元数据。
 *
 * CI 自动轨与手工发布轨共用本任务：要求显式 `-PbuildId=<唯一标识>` 且不能是 `local`，
 * 输出文件名固定为 `mapping-<versionName>-<versionCode>-<buildId>.txt`（附 `.meta.json`）。
 * mapping 只写到调用方指定的归档目录，不上传公共空间、不放进 APK。
 */
abstract class ArchiveReleaseMappingTask : DefaultTask() {

    @get:InputFile
    abstract val mappingFile: RegularFileProperty

    @get:Input
    abstract val versionName: Property<String>

    @get:Input
    abstract val versionCode: Property<Int>

    @get:Input
    abstract val buildId: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun archive() {
        val mapping = mappingFile.get().asFile
        if (!mapping.isFile || mapping.length() == 0L) {
            throw GradleException(
                "缺少可归档的 release mapping：${mapping.absolutePath}\n" +
                    "请先执行 `./gradlew :app:assembleRelease -PbuildId=<唯一标识>`（mapping 必须与 APK 同一次构建）。",
            )
        }
        val versionName = versionName.get().trim()
        val versionCode = versionCode.get()
        val buildId = buildId.get().trim()
        if (buildId.isEmpty() || buildId == LOCAL_BUILD_ID) {
            throw GradleException(
                "archiveReleaseMapping 必须显式传 `-PbuildId=<唯一标识>`，不能为空或 `$LOCAL_BUILD_ID`。\n" +
                    "正式手工发布：先以同一 `-PbuildId` 构建 APK，再执行本任务；CI 自动注入 GITHUB_SHA。",
            )
        }
        requireSafeToken("buildId", buildId)
        requireSafeToken("versionName", versionName)

        val baseName = "mapping-$versionName-$versionCode-$buildId"
        val outDir = outputDir.get().asFile
        if (!outDir.exists() && !outDir.mkdirs()) {
            throw GradleException("无法创建 mapping 归档目录：${outDir.absolutePath}")
        }
        val mappingTarget = File(outDir, "$baseName.txt")
        val metaTarget = File(outDir, "$baseName.meta.json")
        copyAtomically(mapping, mappingTarget)
        val sha256 = sha256(mapping)
        val meta = buildString {
            appendLine("{")
            appendLine("  \"schema\": 1,")
            appendLine("  \"versionName\": \"$versionName\",")
            appendLine("  \"versionCode\": $versionCode,")
            appendLine("  \"buildId\": \"$buildId\",")
            appendLine("  \"mappingFileName\": \"${mappingTarget.name}\",")
            appendLine("  \"mappingSizeBytes\": ${mapping.length()},")
            appendLine("  \"mappingSha256\": \"$sha256\"")
            appendLine("}")
        }
        metaTarget.writeText(meta)
        logger.lifecycle("mapping 已归档：${mappingTarget.absolutePath}")
        logger.lifecycle("mapping 元数据：${metaTarget.absolutePath}（buildId=$buildId，sha256=$sha256）")
        logger.lifecycle(
            "提醒：归档目录必须为私有、受控、可检索位置，保留不少于 90 天；" +
                "不要提交公开仓库、不要放进 APK、不要上传到公共 issue。",
        )
    }

    private fun requireSafeToken(name: String, value: String) {
        if (!SAFE_TOKEN.matches(value)) {
            throw GradleException("$name 含非法字符（仅允许字母/数字/._-）：$value")
        }
    }

    private fun copyAtomically(source: File, target: File) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        Files.copy(source.toPath(), temp.toPath(), StandardCopyOption.REPLACE_EXISTING)
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val LOCAL_BUILD_ID = "local"
        val SAFE_TOKEN = Regex("""[A-Za-z0-9._-]+""")
    }
}

/**
 * 从应用内保存的诊断 JSON（`.json` 文件）提取堆栈并调用 R8 Retrace。
 *
 * - 优先还原 `exception.stack`，没有时使用 `exitInfo.trace`（Native/ANR）；
 * - 若 mapping 旁有 `*.meta.json`（或显式传 `-PmappingMeta=`），校验报告 `app.buildId`
 *   与 mapping 的 `buildId` 一致，不一致直接失败；
 * - 没有元数据时只提示无法自动校验，不静默假定匹配。
 */
abstract class RetraceCrashReportTask : DefaultTask() {

    @get:InputFile
    abstract val mappingFile: RegularFileProperty

    @get:InputFile
    abstract val reportFile: RegularFileProperty

    @get:Optional
    @get:InputFile
    abstract val mappingMetaFile: RegularFileProperty

    @get:InputDirectory
    abstract val buildToolsRoot: DirectoryProperty

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @get:Inject
    abstract val exec: ExecOperations

    @TaskAction
    fun run() {
        val mapping = mappingFile.get().asFile
        if (!mapping.isFile) {
            throw GradleException(
                "缺少 mapping 文件：${mapping.absolutePath}\n" +
                    "使用同一次构建归档的 mapping-<versionName>-<versionCode>-<buildId>.txt，" +
                    "或用 `-Pmapping=<path>` 指定。",
            )
        }
        val report = reportFile.get().asFile
        if (!report.isFile) {
            throw GradleException(
                "缺少诊断 JSON：${report.absolutePath}\n" +
                    "用 `-Preport=<path>` 指向从诊断页“保存诊断文件（JSON）”导出的文件。",
            )
        }
        val root = try {
            Json.parseToJsonElement(report.readText()).jsonObject
        } catch (error: Exception) {
            throw GradleException("诊断 JSON 解析失败：${report.absolutePath}", error)
        }
        val app = root.optionalObject("app")
        val buildId = app?.get("buildId")?.jsonPrimitive?.contentOrNull.orEmpty()
        val versionName = app?.get("versionName")?.jsonPrimitive?.contentOrNull.orEmpty()
        val versionCode = app?.get("versionCode")?.jsonPrimitive?.contentOrNull.orEmpty()
        val stack = root.optionalObject("exception")?.get("stack")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: root.optionalObject("exitInfo")?.get("trace")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: throw GradleException("诊断 JSON 中没有可还原的堆栈/轨迹（exception.stack / exitInfo.trace 均为空）。")

        val metaFile = mappingMetaFile.orNull?.asFile
            ?: File(mapping.parentFile, mapping.name.removeSuffix(".txt") + ".meta.json").takeIf { it.isFile }
        if (metaFile != null && metaFile.isFile) {
            val metaBuildId = try {
                Json.parseToJsonElement(metaFile.readText()).jsonObject["buildId"]?.jsonPrimitive?.contentOrNull.orEmpty()
            } catch (error: Exception) {
                throw GradleException("mapping 元数据解析失败：${metaFile.absolutePath}", error)
            }
            if (metaBuildId.isNotEmpty() && buildId != metaBuildId) {
                throw GradleException(
                    "buildId 不一致，拒绝使用不匹配的 mapping 还原：\n" +
                        "  报告 buildId=$buildId（versionName=$versionName, versionCode=$versionCode）\n" +
                        "  mapping buildId=$metaBuildId（${metaFile.absolutePath}）\n" +
                        "请按报告 buildId 取同次构建归档的 mapping。",
                )
            }
            logger.lifecycle("buildId 校验通过：$buildId（versionName=$versionName, versionCode=$versionCode）")
        } else {
            logger.warn(
                "未找到 mapping 元数据（${mapping.name.removeSuffix(".txt")}.meta.json 或 -PmappingMeta）；" +
                    "无法自动校验报告 buildId=$buildId 是否与 mapping 同次构建，请人工确认。",
            )
        }
        if (buildId.isEmpty() || buildId == "local") {
            logger.warn("报告 buildId=$buildId 不是正式构建标识，还原结果仅供本地调试参考。")
        }

        val out = outputFile.get().asFile.apply { parentFile.mkdirs() }
        val stackFile = File(out.parentFile, "report-stack.txt")
        stackFile.writeText(stack + "\n")
        try {
            val retraced = runR8Retrace(exec, mapping, stackFile, buildToolsRoot.get().asFile)
            out.writeText(retraced + "\n")
            logger.lifecycle("诊断报告堆栈已还原 → ${out.absolutePath}")
            logger.lifecycle("----------------------------------------")
            logger.lifecycle(retraced)
            logger.lifecycle("----------------------------------------")
        } finally {
            stackFile.delete()
        }
    }

    private fun JsonObject.optionalObject(key: String): JsonObject? = this[key]?.let { element ->
        runCatching { element.jsonObject }.getOrNull()
    }
}

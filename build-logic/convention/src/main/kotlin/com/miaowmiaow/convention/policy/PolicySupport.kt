package com.miaowmiaow.convention.policy

import java.io.File

/** 定位仓库根目录下的策略配置文件；优先使用系统属性覆盖（单测/兜底用）。 */
internal fun resolvePolicyFile(relativePath: String, override: String?): File {
    if (!override.isNullOrBlank()) return File(override)
    val root = generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile }
        ?: error("未找到仓库根目录（settings.gradle.kts），无法定位 $relativePath")
    return File(root, relativePath)
}

/** 读取并校验策略配置文件；校验失败抛出 [IllegalArgumentException] 并列出全部问题。 */
internal fun <T> loadValidatedPolicy(
    file: File,
    label: String,
    parse: (String) -> T,
    validate: (T) -> List<String>,
): T {
    require(file.isFile) { "${label}配置不存在：${file.absolutePath}" }
    val policy = parse(file.readText())
    val errors = validate(policy)
    require(errors.isEmpty()) {
        "${label}配置无效（${file.name}）：\n" + errors.joinToString("\n") { "  - $it" }
    }
    return policy
}

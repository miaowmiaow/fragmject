// Top-level build file. Convention plugins (build-logic) handle most subproject configuration.
// These apply-false declarations are required for the version catalog to resolve plugin versions.
plugins {
    base
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    // :benchmark 是 com.android.test 模块，只产出仪器测试 APK，不进生产包
    alias(libs.plugins.android.test) apply false
    // Baseline Profile 生成/合并插件（app 侧为 consumer，benchmark 侧为 producer）
    alias(libs.plugins.androidx.baselineprofile) apply false
    alias(libs.plugins.detekt)
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.parcelize) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room3) apply false
    alias(libs.plugins.fragmject.android.stability.check)
    alias(libs.plugins.fragmject.android.dependency.guard)
}

// detekt 在根项目统一扫描所有模块的 main 源码（build-logic 是独立构建，不在此范围）。
// 只做纯语法分析、不接类型解析：够用来抓长方法/复杂度过高/坏味道，且不需要各模块先编译。
detekt {
    buildUponDefaultConfig = true
    parallel = true
    config.setFrom(layout.projectDirectory.file("config/detekt/detekt.yml"))
    // 不使用 baseline：存量问题已全部修掉，规则配置见 detekt.yml，
    // 新增违规一律阻断（基线文件会让"问题在哪"失去可见性）。
    source.setFrom(
        fileTree(rootDir) {
            // 必须用 `**`：Gradle 的 `*` 不跨路径分隔符，写成 `*/*/src/...` 会漏掉
            // feature/<域>/impl 这类三层模块（曾漏扫 18 个模块）
            include("**/src/main/java/**/*.kt", "**/src/main/kotlin/**/*.kt")
            exclude("**/build/**", "build-logic/**")
        },
    )
}

// 报告里统一使用相对路径：否则本地（/Users/...）与 CI（/home/runner/...）
// 的绝对路径不同，定位告警时要额外换算。
tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    basePath = rootDir.absolutePath
}

// 将架构守卫任务挂载到 check，确保本地/CI 全量构建时强制校验依赖方向与稳定性配置。
// 两个守卫都与 Configuration Cache 兼容：verifyModuleDependencies 的依赖图与源码范围
// 在配置阶段采集为任务输入，执行期不访问 Project（见 FragmjectAndroidDependencyGuardPlugin）。
tasks.matching { it.name == "check" }.configureEach {
    dependsOn("verifyModuleDependencies", "verifyComposeStabilityConfig")
}

// ====== 单元测试覆盖率门槛（T-04）======
// 口径与 build-logic 中 unitTestCoverageReport 的 classDirectories 过滤一致：
// 只统计可在 JVM 单测执行的逻辑层，已排除 Compose UI 与 Hilt/注解处理器生成类。
// 任务自带各模块报告依赖：直接执行 `./gradlew verifyUnitTestCoverage` 即可。
//
// 定标规则（2026-12-01 重校）：门槛 = 实测值 - 约 2pt 缓冲，**涨上去就抬**。
// 本次实测：feature 汇总 71.9、data-repository 76.9、domain 83.7、network 31.0、
// database 1.4、webview 13.4。data-repository 与 feature 汇总原先分别停在 65 / 50，
// 与实测脱节 12pt / 22pt，已抬到 74 / 70；feature 还从「仅汇总」改为「每模块下限 + 汇总」，
// 单个模块接近 0 不再能被其他模块拉高。
// 每次重校把实测值记在门槛旁，避免下一次评审再问"为什么是这个数"。
//
// 不挂到 check：覆盖率报告需要跑全模块单测 + JaCoCo，挂上去会让本地每次 build 都付出
// 这份成本。本任务自带报告依赖，`./gradlew verifyUnitTestCoverage` 一条命令即可完成；
// CI 显式执行它，门禁不会漏。
tasks.register("verifyUnitTestCoverage") {
    group = "verification"
    description = "校验单元测试行覆盖率门槛（逻辑层口径）；任务自带各模块报告依赖"

    // 自带报告依赖：本地/CI 只跑这一条命令即可完成「生成 + 校验」，
    // 不再依赖调用方先执行 unitTestCoverageReport。
    dependsOn(
        ":core:data-repository:unitTestCoverageReport",
        ":core:domain:unitTestCoverageReport",
        ":core:network:unitTestCoverageReport",
        ":core:database:unitTestCoverageReport",
        ":core:webview:unitTestCoverageReport",
        ":core:image-editor:unitTestCoverageReport",
        ":core:qrscanner:unitTestCoverageReport",
        ":feature:article:impl:unitTestCoverageReport",
        ":feature:auth:impl:unitTestCoverageReport",
        ":feature:authenticator:impl:unitTestCoverageReport",
        ":feature:collection:impl:unitTestCoverageReport",
        ":feature:demo:impl:unitTestCoverageReport",
        ":feature:home:impl:unitTestCoverageReport",
        ":feature:picture:impl:unitTestCoverageReport",
        ":feature:search:impl:unitTestCoverageReport",
        ":feature:user:impl:unitTestCoverageReport",
    )

    // 在配置期取值并让 doLast 闭包捕获局部变量：脚本对象在任务执行时已不可用。
    val coverageRoot = rootDir

    doLast {
        fun lineRatio(moduleDir: File): Pair<Int, Int>? {
            val xml = File(
                moduleDir,
                "build/reports/jacoco/unitTestCoverageReport/unitTestCoverageReport.xml",
            )
            if (!xml.isFile) return null
            val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                // JaCoCo 的 DOCTYPE 指向 report.dtd；不联网、不校验，直接忽略外部实体
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            }
            val root = factory.newDocumentBuilder()
                .parse(xml)
                .documentElement
            var node: org.w3c.dom.Node? = root.firstChild
            while (node != null) {
                if (node is org.w3c.dom.Element &&
                    node.tagName == "counter" &&
                    node.getAttribute("type") == "LINE"
                ) {
                    return node.getAttribute("covered").toInt() to node.getAttribute("missed").toInt()
                }
                node = node.nextSibling
            }
            return null
        }

        fun check(label: String, covered: Int, missed: Int, gate: Double) {
            val total = covered + missed
            val pct = if (total == 0) 100.0 else covered * 100.0 / total
            logger.lifecycle("%-26s %5.1f%% (%d/%d)，门槛 %.0f%%".format(label, pct, covered, total, gate))
            if (pct < gate) {
                throw GradleException("覆盖率未达门槛：$label ${"%.1f".format(pct)}% < $gate%")
            }
        }

        // 静默跳过的修复：feature 实现模块必须全部有报告。缺失即失败并列出路径，
        // 避免因聚合遗漏而只统计到部分模块，表现为一个不可信的百分比。
        val featureImpls = File(coverageRoot, "feature").listFiles()
            ?.filter { it.isDirectory }
            ?.map { File(it, "impl") }
            ?.filter { File(it, "build.gradle.kts").isFile }
            ?.sortedBy { it.path }
            .orEmpty()
        if (featureImpls.isEmpty()) {
            throw GradleException("未找到任何 feature/*/impl 模块，覆盖率门槛无法校验")
        }
        val missingFeatureReports = featureImpls.filter { lineRatio(it) == null }
        if (missingFeatureReports.isNotEmpty()) {
            throw GradleException(
                "以下 feature 实现模块缺少覆盖率报告（请先执行 ./gradlew unitTestCoverageReport）：\n" +
                    missingFeatureReports.joinToString("\n") { "  - ${it.relativeTo(coverageRoot).path}" },
            )
        }
        // 每模块下限 = 2026-12-01 实测 - 约 2pt。新增 feature 必须在此登记，
        // 否则下面的一致性检查会失败，避免新模块悄悄绕过门槛。
        val featureGates = linkedMapOf(
            "article" to 50.0,
            "auth" to 98.0,
            "authenticator" to 70.0,
            "collection" to 98.0,
            "demo" to 78.0,
            "home" to 82.0,
            "picture" to 42.0,
            "search" to 94.0,
            "user" to 90.0,
        )
        val unregistered = featureImpls
            .map { it.parentFile.name }
            .filter { it !in featureGates }
        if (unregistered.isNotEmpty()) {
            throw GradleException(
                "以下 feature 未登记覆盖率门槛（请在 featureGates 中补）：\n" +
                    unregistered.joinToString("\n") { "  - $it" },
            )
        }
        featureGates.forEach { (name, gate) ->
            val ratio = lineRatio(File(coverageRoot, "feature/$name/impl"))
                ?: throw GradleException("缺少 feature:$name:impl 覆盖率报告")
            check("feature:$name:impl", ratio.first, ratio.second, gate)
        }

        val featureCovered = featureImpls.sumOf { lineRatio(it)!!.first }
        val featureMissed = featureImpls.sumOf { lineRatio(it)!!.second }
        check("feature 逻辑层（汇总）", featureCovered, featureMissed, gate = 70.0)

        lineRatio(File(coverageRoot, "core/data-repository"))
            ?.let { check("core:data-repository", it.first, it.second, gate = 74.0) }
            ?: throw GradleException("缺少 core:data-repository 覆盖率报告")

        lineRatio(File(coverageRoot, "core/domain"))
            ?.let { check("core:domain", it.first, it.second, gate = 82.0) }
            ?: throw GradleException("缺少 core:domain 覆盖率报告")

        // core:network 是协议与 HTTP 适配层，Retrofit 接口与拦截器的大部分分支需要真实服务端；
        // 2026-12-01 实测 31.0%，门槛锁 29% 防倒退，补 fake 驱动测试后再抬。
        lineRatio(File(coverageRoot, "core/network"))
            ?.let { check("core:network", it.first, it.second, gate = 29.0) }
            ?: throw GradleException("缺少 core:network 覆盖率报告")

        // core:database / core:webview 的主体依赖 Room / WebView，JVM 覆盖率天然低
        // （2026-12-01 实测 1.4% / 13.4%）。先按现状锁值，禁止继续倒退；
        // 补 JVM 可测部分（加密、KV、缓存策略等）后再抬。
        lineRatio(File(coverageRoot, "core/database"))
            ?.let { check("core:database", it.first, it.second, gate = 1.0) }
            ?: throw GradleException("缺少 core:database 覆盖率报告")

        lineRatio(File(coverageRoot, "core/webview"))
            ?.let { check("core:webview", it.first, it.second, gate = 11.0) }
            ?: throw GradleException("缺少 core:webview 覆盖率报告")

        // 引擎会话化后新增的门槛：只统计 JVM 可测部分（保存管线、权限/会话状态、内容解析）。
        // 2026-12-09 实测 image-editor 25.7%、qrscanner 16.0%；门槛锁「实测 - 2pt」防倒退，
        // 补 Compose 会话测试后再抬。
        lineRatio(File(coverageRoot, "core/image-editor"))
            ?.let { check("core:image-editor", it.first, it.second, gate = 24.0) }
            ?: throw GradleException("缺少 core:image-editor 覆盖率报告")

        lineRatio(File(coverageRoot, "core/qrscanner"))
            ?.let { check("core:qrscanner", it.first, it.second, gate = 15.0) }
            ?: throw GradleException("缺少 core:qrscanner 覆盖率报告")
    }
}
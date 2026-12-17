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
    // 覆盖率门槛：任务注册与模块自动接线在 build-logic 中完成，
    // 门槛 / 实测基准 / 汇总规则统一读取 config/coverage-gates.json。
    alias(libs.plugins.fragmject.android.coverage.gate)
}

// detekt 在根项目统一扫描所有模块的 main 源码（build-logic 是独立构建，不在此范围）。
// 通过 classpath 接入各模块编译产物后启用类型解析：默认配置中的类型感知规则
// （coroutines 规则集、UnnecessarySafeCall / UselessCallOnNotNull 等）不再被静默跳过。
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

// 报告里统一使用相对路径：否则本地（/Users/...）与 CI（/home/runner/...）的
// 绝对路径不同，定位告警时要额外换算。
//
// 类型解析：根 detekt 任务扫描全部模块源码，classpath 需汇总各 Android 模块的
// debugCompileClasspath 以及本模块 Kotlin/Java 编译输出（类型解析需要解析跨文件类型）。
// 在 projectsEvaluated 阶段收集，避免根项目脚本早于子项目评估拿不到 configurations。
gradle.projectsEvaluated {
    val compileTasks = rootProject.subprojects.mapNotNull { sub ->
        sub.tasks.findByName("compileDebugKotlin")
    }
    // 复用 Android 编译 classpath 的变体视图（显式指定 android-classes-jar，避免同项目下
    // jar / r-class-jar / lint 等变体歧义），再并入各模块 Kotlin/Java 编译输出。
    val dependencyClasspath = rootProject.subprojects.mapNotNull { sub ->
        val configuration = sub.configurations.findByName("debugCompileClasspath") ?: return@mapNotNull null
        configuration.incoming.artifactView {
            attributes {
                attribute(
                    org.gradle.api.attributes.Attribute.of("artifactType", String::class.java),
                    "android-classes-jar",
                )
            }
        }.files
    }
    val compileOutputs = compileTasks.map { it.outputs.files }
    val typeResolutionClasspath = rootProject.provider {
        dependencyClasspath.flatMap { it.files } + compileOutputs.flatMap { it.files }
    }
    rootProject.tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
        basePath = rootDir.absolutePath
        jvmTarget = "21"
        classpath.setFrom(typeResolutionClasspath)
        dependsOn(compileTasks)
    }
}

// 将架构守卫任务挂载到 check，确保本地/CI 全量构建时强制校验依赖方向、文档新鲜度与稳定性配置。
// 两个守卫都与 Configuration Cache 兼容：verifyModuleDependencies 的依赖图与源码范围
// 在配置阶段采集为任务输入，执行期不访问 Project（见 FragmjectAndroidDependencyGuardPlugin）。
tasks.matching { it.name == "check" }.configureEach {
    dependsOn(
        "verifyModuleDependencies",
        "verifyComposeStabilityConfig",
        "checkArchitectureDocs",
    )
}

// 覆盖率门槛任务 `verifyUnitTestCoverage` 由 `fragmject.android.coverage-gate` 插件注册：
// 模块清单由 Gradle 模型自动收集（不再手工维护 dependsOn 列表），门槛读取
// config/coverage-gates.json。任务自带各模块报告依赖，直接执行
// `./gradlew verifyUnitTestCoverage` 即可完成「生成 + 校验」；不挂到 check
// （全模块单测 + JaCoCo 成本高，CI 显式执行它，门禁不会漏）。

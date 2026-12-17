import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `kotlin-dsl`
}

group = "com.example.fragmject.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_21
    }
}

dependencies {
    compileOnly(libs.androidx.room3.gradle.plugin)
    compileOnly(libs.gradle)
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.kotlin.compose.gradle.plugin)
    // 字符串加密插桩：ASM 只在构建期使用，不进入任何运行时 classpath
    // tree API（MethodNode / InsnList）是独立构件 asm-tree，只依赖 asm 会缺包
    implementation(libs.asm)
    implementation(libs.asm.tree)
    // 架构策略 / 覆盖率门槛 JSON 的解析（单一数据源 config/*.json）
    implementation(libs.kotlinx.serialization.json)

    // 守卫判定规则（GuardRules）的纯 JVM 单测，不进入任何运行时 classpath
    testImplementation(libs.junit)
}

// 跨构建共享协议：ShellCodecParityTest 在测试运行时用 JavaCompiler 现编译
// `:shell` 的 ShellCodec.java，再与打包端（ShellPayload）逐字节比对。
// 该文件属于另一个构建，无法用依赖表达，因此显式传绝对路径（测试里会断言它存在）。
tasks.withType<Test>().configureEach {
    systemProperty(
        "fragmject.shellCodecSource",
        layout.projectDirectory
            .file("../../shell/src/main/java/com/example/shell/ShellCodec.java")
            .asFile.absolutePath,
    )
    // 单一数据源与仓库根路径：单测直接读取真实配置与 settings.gradle.kts 做一致性校验
    systemProperty(
        "fragmject.architecturePolicy",
        layout.projectDirectory.file("../../config/architecture-policy.json").asFile.absolutePath,
    )
    systemProperty(
        "fragmject.coverageGates",
        layout.projectDirectory.file("../../config/coverage-gates.json").asFile.absolutePath,
    )
    systemProperty("fragmject.repoRoot", layout.projectDirectory.file("../..").asFile.absolutePath)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = libs.plugins.fragmject.android.application.get().pluginId
            implementationClass = "com.example.fragmject.convention.FragmjectAndroidApplicationPlugin"
        }
        register("androidCompose") {
            id = libs.plugins.fragmject.android.compose.get().pluginId
            implementationClass = "com.example.fragmject.convention.FragmjectAndroidComposePlugin"
        }
        register("androidComposeRuntime") {
            // 直接硬编码 id：避免与 fragmject-android-compose 产生版本目录访问器前缀冲突
            // （fragmject.android.compose-runtime 是 compose 的前缀扩展，无法共存于 catalog 访问器）
            id = "fragmject.android.compose-runtime"
            implementationClass = "com.example.fragmject.convention.FragmjectAndroidComposeRuntimePlugin"
        }
        register("kotlinParcelize") {
            id = libs.plugins.fragmject.kotlin.parcelize.get().pluginId
            implementationClass = "com.example.fragmject.convention.FragmjectKotlinParcelizePlugin"
        }
        register("kotlinSerialization") {
            id = libs.plugins.fragmject.kotlin.serialization.get().pluginId
            implementationClass = "com.example.fragmject.convention.FragmjectKotlinSerializationPlugin"
        }
        register("securityStringFog") {
            // 安全库自身的字符串插桩（默认开启），见 FragmjectSecurityStringFogPlugin
            id = "fragmject.security.stringfog"
            implementationClass = "com.example.fragmject.convention.FragmjectSecurityStringFogPlugin"
        }
        register("securityConfig") {
            // 宿主侧注入签名摘要的插件；id 硬编码，避免与其它 fragmject.* 访问器前缀冲突
            id = "fragmject.security.config"
            implementationClass = "com.example.fragmject.convention.FragmjectSecurityConfigPlugin"
        }
        register("androidHilt") {
            id = libs.plugins.fragmject.android.hilt.get().pluginId
            implementationClass = "com.example.fragmject.convention.FragmjectAndroidHiltPlugin"
        }
        register("androidLibrary") {
            id = libs.plugins.fragmject.android.library.get().pluginId
            implementationClass = "com.example.fragmject.convention.FragmjectAndroidLibraryPlugin"
        }
        register("androidRoom") {
            id = libs.plugins.fragmject.android.room.get().pluginId
            implementationClass = "com.example.fragmject.convention.FragmjectAndroidRoomPlugin"
        }
        register("stabilityCheck") {
            id = libs.plugins.fragmject.android.stability.check.get().pluginId
            implementationClass = "com.example.fragmject.convention.FragmjectAndroidStabilityCheckPlugin"
        }
        register("dependencyGuard") {
            id = libs.plugins.fragmject.android.dependency.guard.get().pluginId
            implementationClass = "com.example.fragmject.convention.FragmjectAndroidDependencyGuardPlugin"
        }
        register("coverageGate") {
            id = libs.plugins.fragmject.android.coverage.gate.get().pluginId
            implementationClass = "com.example.fragmject.convention.FragmjectAndroidCoverageGatePlugin"
        }
        register("roborazzi") {
            // 截图基线对比：默认 verify，-ProborazziRecord=true 时更新基线
            id = "fragmject.test.roborazzi"
            implementationClass = "com.example.fragmject.convention.FragmjectRoborazziPlugin"
        }
    }
}

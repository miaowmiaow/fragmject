package com.miaowmiaow.convention.plugin

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import com.miaowmiaow.convention.FRAGMJECT_JAVA_VERSION
import com.miaowmiaow.convention.FragmjectConfig
import com.miaowmiaow.convention.configureFragmjectLint
import com.miaowmiaow.convention.configureUnitTestCoverage
import com.miaowmiaow.convention.configureUnitTestJvmArgs
import com.miaowmiaow.convention.retrace.configureCrashRetrace
import com.miaowmiaow.convention.security.configureStringFogForApplication
import com.miaowmiaow.convention.shell.configureDexShell
import com.miaowmiaow.convention.shell.configureResourceObfuscation

class FragmjectAndroidApplicationPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.application")

            val config = FragmjectConfig.load(this)

            configure<ApplicationExtension> {
                compileSdk = config.compileSdk
                // minor 版本（如 37.1）：Compose 1.13 起的 AAR 元数据要求 compileSdk ≥ 37.1
                config.compileSdkMinor?.let { compileSdkMinor = it }
                defaultConfig {
                    minSdk = config.minSdk
                    targetSdk = config.targetSdk
                }
                compileOptions {
                    sourceCompatibility = FRAGMJECT_JAVA_VERSION
                    targetCompatibility = FRAGMJECT_JAVA_VERSION
                }
                lint.configureFragmjectLint()
            }

            configureUnitTestCoverage()
            // H2 字符串加密：默认关闭，`-PenableStringFog=true` 时对 release/debug 全部变体插桩
            configureStringFogForApplication()
            // H4 资源混淆：默认关闭，`-PenableResObf=true` 时在 packageRelease 之后处理产物
            configureResourceObfuscation()
            // H6/S1 DEX 壳：默认关闭，`-PenableDexShell=true` 时注册 packShellRelease
            configureDexShell()
            // 崩溃栈还原：`./gradlew :app:retraceReleaseCrash`（用 mapping 把混淆栈还原）
            configureCrashRetrace()
            // JVM 单测：Robolectric 需要 JDK 强封装的 --add-opens（否则 setUpApplicationState 直接失败）
            configureUnitTestJvmArgs()
        }
    }
}
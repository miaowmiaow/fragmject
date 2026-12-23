package com.miaowmiaow.convention.plugin

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import com.miaowmiaow.convention.FRAGMJECT_JAVA_VERSION
import com.miaowmiaow.convention.FragmjectConfig
import com.miaowmiaow.convention.configureFragmjectLint
import com.miaowmiaow.convention.configureUnitTestCoverage
import com.miaowmiaow.convention.configureUnitTestJvmArgs
import com.miaowmiaow.convention.defaultNamespace
import com.miaowmiaow.convention.security.configureStringFogForLibrary

class FragmjectAndroidLibraryPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")
        val config = FragmjectConfig.load(this)

        configure<LibraryExtension> {
            namespace = defaultNamespace()
            compileSdk = config.compileSdk
            // minor 版本（如 37.1）：Compose 1.13 起的 AAR 元数据要求 compileSdk ≥ 37.1
            config.compileSdkMinor?.let { compileSdkMinor = it }
            defaultConfig { minSdk = config.minSdk }
            compileOptions {
                sourceCompatibility = FRAGMJECT_JAVA_VERSION
                targetCompatibility = FRAGMJECT_JAVA_VERSION
            }
            lint.configureFragmjectLint()
        }

        configureUnitTestJvmArgs()
        configureUnitTestCoverage()
        // H2 字符串加密：与 application 侧同一套开关与白名单
        configureStringFogForLibrary()
    }
}
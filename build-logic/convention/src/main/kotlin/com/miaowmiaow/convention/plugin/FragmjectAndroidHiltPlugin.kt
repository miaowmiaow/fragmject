package com.miaowmiaow.convention.plugin

import org.gradle.api.Plugin
import org.gradle.api.Project
import com.miaowmiaow.convention.libs

/**
 * Hilt 约定插件（id = "fragmject.android.hilt"）。
 *
 * 自动完成：
 * - 应用 com.google.dagger.hilt.android + com.google.devtools.ksp
 * - 添加 hilt-android + hilt-android-compiler(ksp)
 * - 版本号统一从 libs.versions.toml 读取
 * - 把 Hilt 注解处理器类路径上的 kotlin-metadata-jvm 对齐到项目的 Kotlin 版本
 */
class FragmjectAndroidHiltPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.google.dagger.hilt.android")
            pluginManager.apply("com.google.devtools.ksp")

            dependencies.apply {
                add("implementation", libs.findLibrary("hilt-android").get())
                add("ksp", libs.findLibrary("hilt-android-compiler").get())
            }

            // dagger-compiler 传递依赖的 kotlin-metadata-jvm 固定在它自己编译时的版本（如 2.3.21），
            // 该库只能读取"自身版本 +1"以内的 Kotlin 元数据。项目里的 Kotlin 版本更高时，
            // hiltJavaCompile 读取本工程 Kotlin 类的元数据会直接失败：
            //   Provided Metadata instance has version 2.5.0, while maximum supported version is 2.4.0
            // kotlin-metadata-jvm 与 Kotlin 同版本发布，故将处理器类路径上的它强制对齐到目录里声明的版本。
            // findLibrary 返回 Optional<Provider<...>>：两次 get() 分别取出 Optional 与 Provider 的值。
            val kotlinMetadataJvm = libs.findLibrary("kotlin-metadata-jvm").get().get()
            val kotlinMetadataJvmNotation =
                "${kotlinMetadataJvm.module}:${kotlinMetadataJvm.versionConstraint.requiredVersion}"
            configurations.configureEach {
                if (name.startsWith("hiltAnnotationProcessor")) {
                    resolutionStrategy.force(kotlinMetadataJvmNotation)
                }
            }
        }
    }
}
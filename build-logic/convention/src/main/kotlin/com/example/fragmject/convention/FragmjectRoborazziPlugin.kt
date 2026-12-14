package com.example.fragmject.convention

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test

/**
 * Roborazzi 截图测试约定插件（id = `fragmject.test.roborazzi`）。
 *
 * - 默认 verify：与 `src/test/screenshots/<platform>` 下的基线逐像素对比，不一致即失败；
 * - 更新基线：`./gradlew ... -ProborazziRecord=true`，只写图不校验；
 * - 基线按平台分目录：macOS（本地）与 Linux（CI）分别维护，避免 Skia/字体跨 OS 差异
 *   让 CI 与本地互相误报；Linux 基线由 `screenshots-record.yml` 在 Ubuntu 录制。
 */
class FragmjectRoborazziPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        with(target) {
            val record = providers.gradleProperty("roborazziRecord")
                .map { it.toBoolean() }
                .getOrElse(false)
            val platform = if (System.getProperty("os.name").lowercase().contains("mac")) {
                "macos"
            } else {
                "linux"
            }
            tasks.withType(Test::class.java).configureEach {
                systemProperty("roborazzi.test.record", record.toString())
                systemProperty("roborazzi.test.verify", (!record).toString())
                systemProperty("roborazzi.baseline.platform", platform)
            }
        }
    }
}

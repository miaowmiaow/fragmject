// 仓库清单与顺序只在 gradle/dependency-repositories.settings.gradle.kts 维护一份，
// build-logic/settings.gradle.kts 应用同一份脚本。
apply(from = File(settingsDir, "gradle/dependency-repositories.settings.gradle.kts"))

pluginManagement {
    includeBuild("build-logic")
}

rootProject.name = "fragmject"

include(":app")
// Macrobenchmark / Baseline Profile 采集模块：只跑仪器测试，不参与生产打包
include(":benchmark")
// DEX 壳的壳代码（H6/S1）：纯 Java、零依赖，只作为构建产物被打进 APK，
// **不进入任何 runtime classpath**（:app 不依赖它，避免壳类混进业务 dex）
include(":shell")
// 运行期安全防护库（可独立交付给其他项目）
include(":security")
include(":core:android-platform")
include(":core:data-repository")
include(":core:diagnostics")
include(":core:data-contract")
include(":core:database")
include(":core:designsystem")
include(":core:domain")
include(":core:image-editor")
include(":core:model")
include(":core:navigation-runtime")
include(":core:navigation-contract")
include(":core:network")
include(":core:testing")
include(":core:ui")
include(":core:webview")
include(":feature:article:api")
include(":feature:article:impl")
include(":feature:otp:api")
include(":feature:otp:impl")
include(":feature:auth:api")
include(":feature:auth:impl")
include(":feature:calendar:api")
include(":feature:calendar:impl")
include(":feature:collection:api")
include(":feature:collection:impl")
include(":feature:demo:api")
include(":feature:demo:impl")
include(":feature:diagnostics:api")
include(":feature:diagnostics:impl")
include(":feature:home:api")
include(":feature:home:impl")
include(":feature:picture:api")
include(":feature:picture:impl")
include(":feature:search:api")
include(":feature:search:impl")
include(":feature:user:api")
include(":feature:user:impl")
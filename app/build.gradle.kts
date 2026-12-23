@file:Suppress("UnstableApiUsage")

import com.miaowmiaow.convention.security.FragmjectSecurityConfigExtension
import com.miaowmiaow.convention.loadConfigProperties
import com.miaowmiaow.convention.loadKeystoreProperties
import com.miaowmiaow.convention.policy.isHardeningEnabled


plugins {
    id("fragmject.android.application")
    // 安全库宿主配置：构建期校验签名来源（生产变体缺失则构建失败），摘要由 :security 编译进 native
    id("fragmject.security.config")
    id("fragmject.android.compose")
    id("fragmject.android.hilt")
    // consumer 侧：提供 :app:generateBaselineProfile，并把生成的 profile 落到
    // app/src/<variant>/generated/baselineProfiles，由 AGP 在打包时编译进 APK
    alias(libs.plugins.androidx.baselineprofile)
}

val configProperties = loadConfigProperties()

/**
 * 崩溃信封与 mapping 归档共用的构建标识。
 *
 * CI / 正式手工发布必须显式传 `-PbuildId=<唯一标识>`（如完整 commit SHA）；
 * 本地开发缺省为 `local`，归档任务会拒绝把 `local` 当作可还原的正式归档。
 */
val buildId: String = providers.gradleProperty("buildId").getOrElse("local").takeIf { it.isNotBlank() } ?: "local"
val escapedBuildId: String = buildId.replace("\\", "\\\\").replace("\"", "\\\"")

/**
 * 矩阵测试用的 ABI 覆盖（`-PmatrixAbi=x86_64`）。
 *
 * 默认只出 arm64-v8a：本机是 Apple Silicon，跑不了 x86 镜像；而 GitHub Actions 的 runner 是 x86，
 * 只能跑 x86_64 模拟器。CI 的版本矩阵因此用这个参数单独出一份 x86_64 的壳包，
 * 真实发布产物（不带该参数）不受影响。
 */
val matrixAbi: String? = providers.gradleProperty("matrixAbi").orNull

/**
 * DEX 壳开关（H6/S1）：打开后 manifest 的 android:name 指向壳类，
 * 同时 build-logic 会注册 packShellRelease 把产物打成壳。
 * 两者必须成对出现，否则会得到「manifest 指向不存在的类」的包。
 */
val dexShellEnabled = isHardeningEnabled("enableDexShell", default = false)

val keystoreProperties = loadKeystoreProperties()

// 安全库签名来源：本仓库显式声明自己的【测试密钥】（有意入库，仅测试用）。
// 使用方工程应在自己的 build 脚本里配置 securityConfig，不要依赖任何仓库内的 keystore。
configure<FragmjectSecurityConfigExtension> {
    keystoreFile = keystoreProperties.getProperty("storeFile")
    keyAlias = keystoreProperties.getProperty("keyAlias")
    keystorePassword = keystoreProperties.getProperty("storePassword")
}


android {
    namespace = "com.miaowmiaow.app"

    // 安全防护的 native（libappsecurity.so）随 :security 模块编译，app 只负责打包与 ABI 过滤，
    // 因此这里不再有 ndkVersion / externalNativeBuild（NDK 版本统一声明在根目录 config.properties，
    // 由 :security 读取；可用 -PsecurityNdkVersion 单独覆盖）。

    defaultConfig {
        applicationId = configProperties.getProperty("applicationId")
        versionCode = configProperties.getProperty("versionCode").toInt()
        versionName = configProperties.getProperty("versionName")
        ndk {
            //noinspection ChromeOsAbiSupport
            abiFilters += // 矩阵构建：只带指定 ABI（CI 用 x86_64）
                matrixAbi ?: "arm64-v8a"
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
        // 单渠道无 flavor/dimension：manifest 占位符直接收敛到 defaultConfig
        manifestPlaceholders["app_channel_value"] = "free"
        manifestPlaceholders["app_name_value"] = "玩Android"
        // Application 入口：默认是真实实现；开壳时替换为壳类（壳类由 shell dex 提供）
        manifestPlaceholders["applicationName"] = if (dexShellEnabled) {
            "com.miaowmiaow.shell.StubApplication"
        } else {
            "com.miaowmiaow.app.FragmjectApplication"
        }
        // 矩阵测试专用：打开 PLT/GOT 检测（默认关，见 SecurityCheck.PLT_HOOK 的说明）。
        // 只在 -PenablePltCheck=true 时为 true，正式产物恒为 false。
        buildConfigField(
            "boolean",
            "ENABLE_PLT_CHECK",
            providers.gradleProperty("enablePltCheck").map(String::toBoolean).getOrElse(false).toString(),
        )
        buildConfigField("String", "BUILD_ID", "\"$escapedBuildId\"")
        // 签名来源由 `fragmject.security.config` 校验（生产变体缺失时构建失败）；
        // 期望摘要由 :security 编译进 native，不再注入 BuildConfig。
    }

    buildFeatures {
        buildConfig = true
    }

    // 中文单语应用：AndroidX 库自带 84 套翻译，全部打进 release 只增加
    // resources.arsc 与 APK 体积。只保留默认中文与繁简变体，非中文系统
    // 回落到各库的默认资源（本工程 app 文案本身只有 values/ 一份中文）。
    androidResources {
        localeFilters += listOf("zh", "zh-rCN", "zh-rTW", "zh-rHK")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // 仓库内的 keystore.properties / keystore.key 是有意提供的【测试专用】密钥，不用于正式发布，
    // 入库属于有意为之，不视为凭据泄漏；正式发布请使用独立的私有签名并通过安全方式管理。
    // 仅当 keystore.properties 存在且配置完整时才创建 config，否则走默认 debug 签名
    signingConfigs {
        if (keystoreProperties.containsKey("storeFile")) {
            create("config") {
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
            }
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("config")
        }
        debug {
            isDebuggable = true
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("config")
        }
    }
}

dependencies {
    // JSR-330 注解（@Inject/@Singleton）显式声明，禁止依赖传递
    implementation(libs.javax.inject)
    // 无 :core:android-platform：该模块只被 core 内部消费，app 经领域端口间接使用，
    // 依赖守卫 APP_ALLOWED_DEPENDENCIES 已不再放行此边
    // data-repository / database：app 源码零 import，仅因其中 @Module/@InstallIn 需进入
    // Hilt SingletonComponent 而声明（组合根聚合），勿删
    // 运行期安全防护库（H7 阶段二：已从 app/security 搬到顶层 :security）
    implementation(project(":security"))
    implementation(project(":core:data-repository"))
    implementation(project(":core:diagnostics"))
    implementation(project(":core:database"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:domain"))
    implementation(project(":core:navigation-runtime"))
    implementation(project(":core:navigation-contract"))
    implementation(project(":core:network"))
    implementation(project(":core:webview"))
    // 全局装饰层（漂浮宠物）位于 app 源码内：叠在导航图之上，只由组合根持有；
    // 其他 core/feature 模块不得依赖 :app，因此 feature 无法引用它。
    // feature:*:impl —— 组合根聚合 NavContent / Hilt 入口
    implementation(project(":feature:article:impl"))
    implementation(project(":feature:otp:impl"))
    implementation(project(":feature:auth:impl"))
    implementation(project(":feature:calendar:impl"))
    implementation(project(":feature:collection:impl"))
    implementation(project(":feature:demo:impl"))
    implementation(project(":feature:diagnostics:impl"))
    implementation(project(":feature:home:impl"))
    implementation(project(":feature:search:impl"))
    implementation(project(":feature:user:impl"))
    implementation(project(":feature:picture:impl"))
    // feature:*:api —— 组合根要用各 feature 的 NavKey 装配导航图（AppNavGraph / DeepLinkMatchers /
    // AppNavigators），必须显式声明：impl 侧已降为 implementation，不再传递，删掉任一条即编译失败
    implementation(project(":feature:article:api"))
    implementation(project(":feature:otp:api"))
    implementation(project(":feature:auth:api"))
    implementation(project(":feature:calendar:api"))
    implementation(project(":feature:collection:api"))
    implementation(project(":feature:demo:api"))
    implementation(project(":feature:diagnostics:api"))
    implementation(project(":feature:home:api"))
    implementation(project(":feature:search:api"))
    implementation(project(":feature:user:api"))
    implementation(project(":feature:picture:api"))

    implementation(libs.androidx.activity)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // entry 级 ViewModelStore：ViewModel 随 NavEntry 出栈而清除（NavDisplay 的 entryDecorators）
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    // Coil 3 的核心不再内置 HTTP 获取，必须单独引入网络层；ImageLoader 在 FragmjectApplication 里
    // 用 OkHttpNetworkFetcherFactory(图片专用 OkHttpClient) 显式装配，并关闭了 ServiceLoader 自动注册
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)
    implementation(libs.coil.video)
    // 显式声明：FragmjectApplication 直接使用 okhttp3.OkHttpClient 装配 Coil 的网络层，
    // 不依赖 coil-network-okhttp 传递进来的版本（它编译在 okhttp 4.x 上，实际由本工程的 5.x 仲裁）
    implementation(libs.okhttp)

    // API 26–27 没有安装期 profile 编译，需 ProfileInstaller 在本机异步 dexopt；
    // API 28+ 由系统在安装时直接消费 APK 内的 baseline profile，此依赖不参与该路径。
    implementation(libs.androidx.profileinstaller)

    // Baseline Profile 采集入口：只在 generateBaselineProfile 时驱动 :benchmark 跑仪器测试，
    // 不进入任何运行时 / 打包产物（见 dependencies-policy 的测试模块说明）
    baselineProfile(project(":benchmark"))

    testImplementation(libs.junit)
    testImplementation(libs.konsist)
    // 架构测试读取 config/architecture-policy.json（单一数据源）
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}

import com.example.fragmject.convention.FRAGMJECT_JAVA_VERSION
import com.example.fragmject.convention.loadConfigProperties

plugins {
    id("com.android.library")
}

val configProperties = loadConfigProperties()

/**
 * DEX 壳的「壳代码」模块（H6 / S1）。
 *
 * ============================ 约束（勿改） ============================
 * 1. **纯 Java、零依赖**：壳 dex 会被塞进 APK 作为唯一的 `classes.dex`，
 *    任何依赖（Kotlin stdlib、androidx）都会让壳体积膨胀并暴露更多符号；
 * 2. **不能被 `:app` 依赖**：壳类一旦进入业务 dex，就等于没有壳；
 *    它只以「构建产物」的形式被 `packShellRelease` 任务取用；
 * 3. `compileSdk` / `minSdk` 一律取自 `config.properties`，不在此写死（避免宿主调整后壳模块静默漂移）。
 */
android {
    namespace = "com.example.shell"
    compileSdk = configProperties.getProperty("compileSdkVersion").toInt()

    defaultConfig {
        minSdk = configProperties.getProperty("minSdkVersion").toInt()
    }

    compileOptions {
        sourceCompatibility = FRAGMJECT_JAVA_VERSION
        targetCompatibility = FRAGMJECT_JAVA_VERSION
    }

    // 壳代码不需要 buildConfig / 资源，关掉以减少产物噪音
    buildFeatures {
        buildConfig = false
    }
}

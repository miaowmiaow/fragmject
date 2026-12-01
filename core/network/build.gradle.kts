import com.example.fragmject.convention.loadConfigProperties

plugins {
    id("fragmject.android.library")
    id("fragmject.android.hilt")
}

val configProperties = loadConfigProperties()

val baseUrl: String = configProperties.getProperty("baseUrl")

android {
    defaultConfig {
        buildConfigField("String", "BASE_URL", "\"$baseUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions {
        // CookieJar 在 flush 失败路径调用 android.util.Log；JVM 单测不需要真实日志实现
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // JSR-330 注解（@Inject/@Singleton）显式声明，禁止依赖传递
    implementation(libs.javax.inject)
    implementation(project(":core:android-platform"))
    implementation(project(":core:data-contract"))
    // CookieJar 经 core:domain 的 CookieStore 端口读写会话（WebView 登录后由 OkHttp 复用）
    implementation(project(":core:domain"))
    implementation(project(":core:model"))
    implementation(libs.gson)
    implementation(libs.kotlin.reflect)
    implementation(libs.kotlin.stdlib)
    implementation(libs.kotlinx.coroutines)
    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    testImplementation(libs.junit)
}

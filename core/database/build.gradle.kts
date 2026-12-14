plugins {
    id("fragmject.android.library")
    id("fragmject.kotlin.parcelize")
    id("fragmject.android.room")
    id("fragmject.android.hilt")
}

android {
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric + Room in-memory：历史 200 条上限的 JVM 回归测试
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    // JSR-330 注解（@Inject/@Singleton）显式声明，禁止依赖传递
    implementation(libs.javax.inject)
    implementation(project(":core:android-platform"))
    implementation(project(":core:data-contract"))
    implementation(project(":core:domain"))
    implementation(project(":core:model"))
    implementation(libs.gson)
    implementation(libs.kotlin.stdlib)
    implementation(libs.kotlinx.coroutines)
    implementation(libs.androidx.room3.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)

    // 迁移测试：Room Gradle 插件会把 schemas/ 自动加入 androidTest assets
    androidTestImplementation(libs.androidx.room3.testing)
    androidTestImplementation(libs.androidx.test.runner)
    // junit:junit 由 androidx.test.ext:junit 传递提供，重复声明只会触发 IDE 重复依赖告警
    androidTestImplementation(libs.androidx.test.ext.junit)
}

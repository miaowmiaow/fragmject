plugins {
    id("fragmject.android.library")
    id("fragmject.android.compose")
}

dependencies {
    // 宠物只消费颜色令牌：AppColors。公开签名里没有 designsystem 类型
    // （FishPet 的 color 参数是 Compose 的 Color），故用 implementation 收窄传递暴露面；
    // 消费方（:app）已直接依赖 core:designsystem。
    implementation(project(":core:designsystem"))
    implementation(libs.kotlinx.coroutines)
    implementation(libs.androidx.lifecycle.runtime.compose)

    testImplementation(libs.junit)
}

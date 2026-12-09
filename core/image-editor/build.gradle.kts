plugins {
    id("fragmject.android.library")
    id("fragmject.android.compose")
    id("fragmject.android.hilt")
}

dependencies {
    // JSR-330 注解（@Inject/@Singleton）显式声明，禁止依赖传递
    implementation(libs.javax.inject)
    // domain：仅引用 MediaRepository 落盘端口（保存结果写入相册）
    implementation(project(":core:domain"))
    // android-platform：位图解码（BitmapDecoder 的 Context 扩展）
    implementation(project(":core:android-platform"))

    // androidx.core.graphics.*（createBitmap / scale / values / toColorInt 等）
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines)
    // 会话 ViewModel：提供跨 Activity 重建的保存作用域（viewModelScope）
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // hiltViewModel()：rememberPictureEditorSession 内部注入引擎与作用域
    implementation(libs.hilt.lifecycle.viewmodel.compose)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

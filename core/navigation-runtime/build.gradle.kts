plugins {
    id("fragmject.android.library")
    id("fragmject.android.compose")
}

android {
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(libs.androidx.navigation3.runtime)
    // DetailPane 的 ViewModelStoreOwner 需要 LocalViewModelStoreOwner / ViewModelStore
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // CreationExtras 的 SavedStateRegistryOwner / ViewModelStoreOwner 键与 MutableCreationExtras
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)
    implementation(libs.kotlin.stdlib)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.activity)
}

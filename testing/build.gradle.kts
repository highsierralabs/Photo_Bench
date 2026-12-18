// testing: generated pictures, fixtures, fakes and device helpers (plans/T00-foundation.md §4.6).
// Used only from test source sets (deps-check R6). Depends on no ui/common.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.highsierralabs.photobench.testing"
    buildFeatures {
        compose = true
    }
}

dependencies {
    api(project(":contracts"))
    api(testFixtures(project(":core:model")))
    api(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)

    // Re-exported, so a module's androidTest needs only :testing or :testing-ui.
    api(libs.junit)
    api(libs.androidx.test.runner)
    api(libs.androidx.test.core)
    api(libs.androidx.test.rules)
    api(libs.androidx.test.ext.junit)
    api(libs.androidx.test.espresso.core)
    api(libs.androidx.test.espresso.intents)
    api(libs.androidx.test.uiautomator)
    api(libs.androidx.compose.ui.test.junit4)
    api(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.manifest)
}

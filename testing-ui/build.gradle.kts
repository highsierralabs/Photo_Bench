// testing-ui: test support that needs the shared UI (T13). T00 writes only this file.
// Used only from test source sets (deps-check R6).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.highsierralabs.photobench.testing.ui"
    buildFeatures {
        compose = true
    }
}

dependencies {
    api(project(":testing"))
    api(project(":ui:common"))
    api(libs.androidx.lifecycle.viewmodel.compose)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.manifest)
}

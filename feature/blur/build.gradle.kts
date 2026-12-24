// feature/blur: the blur tool (T15).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.highsierralabs.photobench.feature.blur"
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":ui:common"))
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(project(":imaging"))
    androidTestImplementation(project(":testing-ui"))
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.manifest)
}

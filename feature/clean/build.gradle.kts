// feature/clean: the "Remove metadata" flow (T09).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.highsierralabs.photobench.feature.clean"
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":core:meta"))
    implementation(project(":ui:common"))
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(project(":imaging"))
    androidTestImplementation(project(":testing-ui"))
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.manifest)
}

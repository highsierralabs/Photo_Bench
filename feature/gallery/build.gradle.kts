// feature/gallery: the gallery of one folder the user chooses (T14, version 1.4, architecture.md §14).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.highsierralabs.photobench.feature.gallery"
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":ui:common"))
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(project(":imaging"))
    androidTestImplementation(project(":testing-ui"))
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.manifest)
}

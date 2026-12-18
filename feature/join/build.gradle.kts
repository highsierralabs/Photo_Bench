// feature/join: the join screen (T07).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.highsierralabs.photobench.feature.join"
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":core:join"))
    implementation(project(":ui:common"))
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(project(":imaging"))
    androidTestImplementation(project(":testing-ui"))
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.manifest)
}

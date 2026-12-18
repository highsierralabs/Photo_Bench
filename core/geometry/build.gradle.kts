// core/geometry: crop, straighten and resize maths (T01).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.android.lint)
}

dependencies {
    api(project(":core:model"))

    testImplementation(libs.junit)
    testImplementation(testFixtures(project(":core:model")))
}

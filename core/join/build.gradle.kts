// core/join: join layout maths, seam trims, the cap, empty-space detection (T03).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.android.lint)
}

dependencies {
    api(project(":core:model"))

    testImplementation(libs.junit)
    testImplementation(testFixtures(project(":core:model")))
}

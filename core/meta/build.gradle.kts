// core/meta: container parsers, the metadata report and the stripper (T02).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.android.lint)
}

dependencies {
    api(project(":core:model"))

    testImplementation(libs.junit)
    testImplementation(testFixtures(project(":core:model")))
}

// T02 CCR-2.3: the tests run under a heap like the app's, headless (the root sets headless).
tasks.withType<Test>().configureEach {
    maxHeapSize = "256m"
}

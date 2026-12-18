// core/model: the contracts with no Android type in them (plans/T00-foundation.md §4.2, §4.3).
plugins {
    `java-test-fixtures`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.android.lint)
}

dependencies {
    testImplementation(libs.junit)
}

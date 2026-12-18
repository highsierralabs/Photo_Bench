// Top-level build file. Versions live in gradle/libs.versions.toml.
// The settings every module shares are set here (plans/T00-foundation.md, D-T00-02), so each
// module's own build file holds only its plugins, namespace and dependencies.
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.lint) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// An isolated run (scripts/lib/gradle.mjs) passes -Ppb.buildRoot=.tmp/<id>/b: every module's
// outputs then land in <pb.buildRoot>/<module dir>, the root project's in <pb.buildRoot>/_root.
val pbBuildRoot: String? = providers.gradleProperty("pb.buildRoot").orNull

// -Ppb.benchRelease=true (the scripts' --release-like, plans/T00-foundation.md Follow-up 2, D-T00-46):
// every Android library's instrumented tests build against its release build type, so the test APK,
// which holds the library's own code, is not debuggable; signed with the debug key so it installs.
// Without the property nothing here changes.
val pbBenchRelease: Boolean = providers.gradleProperty("pb.benchRelease").orNull == "true"

allprojects {
    val moduleDir = if (path == ":") "_root" else path.removePrefix(":").replace(':', '/')
    if (pbBuildRoot != null) {
        layout.buildDirectory.set(rootDir.resolve(pbBuildRoot).resolve(moduleDir))
    }
    // :core:join and :feature:join share a leaf name: a group per parent path keeps their
    // coordinates apart.
    val parentPath = path.substringBeforeLast(':', "").removePrefix(":").replace(':', '.')
    group = if (parentPath.isEmpty()) "com.highsierralabs.photobench" else "com.highsierralabs.photobench.$parentPath"
}

subprojects {
    val kotlinModuleName = "photobench-" + path.removePrefix(":").replace(':', '-')

    plugins.withId("com.android.library") {
        extensions.configure<LibraryExtension> {
            compileSdk {
                version = release(36) { minorApiLevel = 1 }
            }
            defaultConfig {
                minSdk = 29
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            if (pbBenchRelease) {
                testBuildType = "release"
                buildTypes.getByName("release") {
                    signingConfig = signingConfigs.getByName("debug")
                }
            }
        }
    }

    plugins.withId("com.android.application") {
        extensions.configure<ApplicationExtension> {
            compileSdk {
                version = release(36) { minorApiLevel = 1 }
            }
            defaultConfig {
                minSdk = 29
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
        }
    }

    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        tasks.withType<Test>().configureEach {
            systemProperty("java.awt.headless", "true")
        }
    }

    tasks.withType<KotlinJvmCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            // Main compilations only: a test compilation keeps Kotlin's own name.
            if (!name.contains("Test")) moduleName.set(kotlinModuleName)
        }
    }
}

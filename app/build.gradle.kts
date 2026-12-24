// app: the activity, navigation, share targets, session restore, the release build (T10 owns app/src).
// compileSdk, minSdk, Java 17 and the test runner come from the root build file.
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing (plans/T00-foundation.md M7, T10 A-1): the properties file -Ppb.keystoreProperties names, else
// .keystores/photo-bench/keystore.properties under the home folder; its keys storeFile (relative to the file's folder),
// storePassword, keyAlias, keyPassword. Else the four PHOTO_BENCH_* environment variables. Else no signing config: AGP
// writes app-release-unsigned.apk and the gate says so. T10 only creates the keystore.
val pbKeystoreFile: File? = (
    providers.gradleProperty("pb.keystoreProperties").orNull?.let { file(it) }
        ?: File(System.getProperty("user.home"), ".keystores/photo-bench/keystore.properties")
    ).takeIf { it.isFile }

data class PbSigning(val storeFile: File, val storePassword: String, val keyAlias: String, val keyPassword: String)

val pbSigning: PbSigning? = when {
    pbKeystoreFile != null -> {
        val p = Properties().apply { pbKeystoreFile.inputStream().use { load(it) } }
        PbSigning(
            pbKeystoreFile.parentFile.resolve(p.getProperty("storeFile")),
            p.getProperty("storePassword"), p.getProperty("keyAlias"), p.getProperty("keyPassword"),
        )
    }
    System.getenv("PHOTO_BENCH_KEYSTORE_FILE") != null -> PbSigning(
        File(System.getenv("PHOTO_BENCH_KEYSTORE_FILE")),
        System.getenv("PHOTO_BENCH_KEYSTORE_PASSWORD") ?: "",
        System.getenv("PHOTO_BENCH_KEY_ALIAS") ?: "",
        System.getenv("PHOTO_BENCH_KEY_PASSWORD") ?: "",
    )
    else -> null
}

if (pbSigning == null) logger.lifecycle("Photo Bench: release unsigned (no keystore found)")

android {
    namespace = "com.highsierralabs.photobench"

    defaultConfig {
        applicationId = "com.highsierralabs.photobench"
        targetSdk = 36
        versionCode = 14
        versionName = "1.6.0"
    }

    signingConfigs {
        if (pbSigning != null) {
            create("release") {
                storeFile = pbSigning.storeFile
                storePassword = pbSigning.storePassword
                keyAlias = pbSigning.keyAlias
                keyPassword = pbSigning.keyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (file("proguard-rules.pro").exists()) {
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            } else {
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            }
            if (pbSigning != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // API lint: every module's main sources, the core modules included, against minSdk 29.
    lint {
        checkOnly += "NewApi"
        checkDependencies = true
        abortOnError = true
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:geometry"))
    implementation(project(":core:meta"))
    implementation(project(":core:join"))
    implementation(project(":contracts"))
    implementation(project(":ui:common"))
    implementation(project(":imaging"))
    implementation(project(":feature:editor"))
    implementation(project(":feature:markup"))
    implementation(project(":feature:join"))
    implementation(project(":feature:save"))
    implementation(project(":feature:clean"))
    implementation(project(":feature:gallery"))
    implementation(project(":feature:blur"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(project(":testing-ui"))
    androidTestImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

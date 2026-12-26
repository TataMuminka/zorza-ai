plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val appVersionName = providers.gradleProperty("zorza.versionName").getOrElse("0.1")
val appVersionCode = providers.gradleProperty("zorza.versionCode").getOrElse("1").toInt()

android {
    namespace = "pl.tatamuminka.zorza"
    compileSdk = 37

    defaultConfig {
        applicationId = "pl.tatamuminka.zorza"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        // Universal APK: no ABI splits, all supported ABIs go into one APK.
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

/**
 * Copies the built debug APK as a versioned universal APK into <root>/APK,
 * e.g. APK/ZorzaAI-0.1-universal.apk.
 */
tasks.register<Copy>("exportUniversalApk") {
    group = "distribution"
    description = "Exports the universal APK as APK/ZorzaAI-<version>-universal.apk"
    dependsOn("assembleDebug")
    from(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
    into(rootProject.layout.projectDirectory.dir("APK"))
    rename { "ZorzaAI-$appVersionName-universal.apk" }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.material3)
    implementation(libs.material.icons.core)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.datastore.preferences)
    // Pinned to the versions present in the local Gradle cache (BOM asks for 1.4.0).
    implementation(libs.savedstate.compose)
    implementation(libs.okio)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

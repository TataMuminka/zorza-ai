import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val appVersionName = providers.gradleProperty("zorza.versionName").getOrElse("0.1")
val appVersionCode = providers.gradleProperty("zorza.versionCode").getOrElse("1").toInt()

// Vulkan backend for llama.cpp (GPU offload). Needs glslc + SPIRV-Headers on the host;
// when they are missing the build falls back to CPU-only.
val vulkanGlslc = providers.gradleProperty("zorza.vulkanGlslc")
    .getOrElse("${System.getProperty("user.home")}/opt/vulkan-deps/glslc")
val spirvHeadersDir = providers.gradleProperty("zorza.spirvHeadersDir")
    .getOrElse("${System.getProperty("user.home")}/opt/vulkan-deps/prefix/share/cmake/SPIRV-Headers")
val vulkanHeadersDir = providers.gradleProperty("zorza.vulkanHeadersDir")
    .getOrElse("${System.getProperty("user.home")}/opt/vulkan-deps/Vulkan-Headers-vulkan-sdk-1.4.370.0/include")
val vulkanEnabled = File(vulkanGlslc).exists() && File(spirvHeadersDir).exists() && File(vulkanHeadersDir + "/vulkan/vulkan.hpp").exists()
if (!vulkanEnabled) {
    logger.warn("Zorza: Vulkan backend DISABLED (missing glslc/SPIRV/Vulkan headers under ~/opt/vulkan-deps) - building CPU-only libzorza_llama.so")
}

// Release signing comes from an untracked keystore.properties in the repo root
// (storeFile, storePassword, keyAlias, keyPassword). Without it the export
// tasks fall back to debug-signed APKs and say so explicitly.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val releaseSigningAvailable = keystorePropertiesFile.exists()
val keystoreProperties = Properties().apply {
    if (releaseSigningAvailable) keystorePropertiesFile.inputStream().use { load(it) }
}
if (!releaseSigningAvailable) {
    logger.warn("Zorza: keystore.properties not found - export tasks will produce debug-signed APKs")
}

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
                if (vulkanEnabled) {
                    arguments += listOf(
                        "-DGGML_VULKAN=ON",
                        "-DGGML_VULKAN_SAFE_SHADERS=ON",
                        "-DVulkan_GLSLC_EXECUTABLE=$vulkanGlslc",
                        "-DSPIRV-Headers_DIR=$spirvHeadersDir",
                        "-DVulkan_INCLUDE_DIR=$vulkanHeadersDir",
                    )
                }
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // Two builds of the same app:
    //  - full:    with the INTERNET permission (model downloads, web tools)
    //  - offline: no INTERNET permission at all; models are imported from a file
    flavorDimensions += "net"
    productFlavors {
        create("full") {
            dimension = "net"
        }
        create("offline") {
            dimension = "net"
            applicationIdSuffix = ".offline"
        }
    }

    signingConfigs {
        if (releaseSigningAvailable) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigningAvailable) {
                signingConfig = signingConfigs.getByName("release")
            }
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

/** Where the exported APK additionally lands (the user's Downloads folder). */
val apkDownloadsDir = providers.gradleProperty("zorza.downloadsDir")
    .getOrElse("${System.getProperty("user.home")}/Pobrane")

val apkDir = rootProject.layout.projectDirectory.dir("APK")

val distBuildType = if (releaseSigningAvailable) "release" else "debug"
val distAssembleTask = if (releaseSigningAvailable) "assemble%sRelease" else "assemble%sDebug"
fun distApk(flavor: String) = layout.buildDirectory.file("outputs/apk/$flavor/$distBuildType/app-$flavor-$distBuildType.apk")

val exportFullApk = tasks.register<Copy>("exportFullApk") {
    group = "distribution"
    description = "Exports the full universal APK as APK/ZorzaAI-<version>-universal.apk"
    dependsOn(distAssembleTask.format("Full"))
    from(distApk("full"))
    into(apkDir)
    rename { "ZorzaAI-$appVersionName-universal.apk" }
}

val exportOfflineApk = tasks.register<Copy>("exportOfflineApk") {
    group = "distribution"
    description = "Exports the offline universal APK as APK/ZorzaAI-<version>-offline-universal.apk"
    dependsOn(distAssembleTask.format("Offline"))
    from(distApk("offline"))
    into(apkDir)
    rename { "ZorzaAI-$appVersionName-offline-universal.apk" }
}

val publishFullApk = tasks.register<Copy>("publishFullApk") {
    group = "distribution"
    description = "Copies ZorzaAI-<version>-universal.apk to $apkDownloadsDir"
    dependsOn(distAssembleTask.format("Full"))
    from(distApk("full"))
    into(apkDownloadsDir)
    rename { "ZorzaAI-$appVersionName-universal.apk" }
}

val publishOfflineApk = tasks.register<Copy>("publishOfflineApk") {
    group = "distribution"
    description = "Copies ZorzaAI-<version>-offline-universal.apk to $apkDownloadsDir"
    dependsOn(distAssembleTask.format("Offline"))
    from(distApk("offline"))
    into(apkDownloadsDir)
    rename { "ZorzaAI-$appVersionName-offline-universal.apk" }
}

/** Exports both flavours (full + offline) and copies them to ~/Pobrane. */
tasks.register("exportUniversalApk") {
    group = "distribution"
    description = "Exports full and offline universal APKs to APK/ and $apkDownloadsDir"
    dependsOn(exportFullApk, exportOfflineApk, publishFullApk, publishOfflineApk)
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

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

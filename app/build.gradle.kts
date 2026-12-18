import org.gradle.api.GradleException
import java.io.File
import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.ksp)
}

fun parseVersionCodeFromSemver(versionName: String): Int {
    val clean = versionName.removePrefix("v").substringBefore('-').trim()
    val parts = clean.split('.')
    if (parts.size != 3) {
        throw GradleException("Unsupported versionName '$versionName': expected MAJOR.MINOR.PATCH (e.g. 1.0.1)")
    }
    val major = parts[0].toIntOrNull() ?: throw GradleException("Invalid major version in '$versionName'")
    val minor = parts[1].toIntOrNull() ?: throw GradleException("Invalid minor version in '$versionName'")
    val patch = parts[2].toIntOrNull() ?: throw GradleException("Invalid patch version in '$versionName'")
    require(minor in 0..99 && patch in 0..99) { "Minor and patch must be in 0..99 for '$versionName'" }
    return major * 10000 + minor * 100 + patch
}

val resolvedVersionName = (project.findProperty("versionName") as String?)
    ?.removePrefix("v")
    ?.takeIf { it.isNotBlank() }
    ?: "3.5.0"
val resolvedVersionCode = (project.findProperty("versionCode") as String?)
    ?.toIntOrNull()
    ?: parseVersionCodeFromSemver(resolvedVersionName)

val envStoreFile = System.getenv("SIGNING_STORE_FILE")?.takeIf { it.isNotBlank() }
val envStorePassword = System.getenv("SIGNING_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
val envKeyAlias = System.getenv("SIGNING_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val envKeyPassword = System.getenv("SIGNING_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val hasEnvSigning = envStoreFile != null && envStorePassword != null && envKeyAlias != null && envKeyPassword != null

val keystorePropsFile = rootProject.file("keystore.properties")
val hasPropsFile = keystorePropsFile.exists()
val isCi = System.getenv("CI") == "true"
val releaseTaskRequested = gradle.startParameter.taskNames.any {
    it.contains("Release", ignoreCase = true) || it.contains("bundle", ignoreCase = true)
}
val bundleTaskRequested = gradle.startParameter.taskNames.any {
    it.contains("bundle", ignoreCase = true)
}

fun resolveStoreFile(path: String): File {
    val candidate = File(path)
    return if (candidate.isAbsolute) candidate else rootProject.file(path)
}

android {
    namespace = "com.mathflow.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mathflow.app"
        minSdk = 26
        targetSdk = 36
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    dependenciesInfo {
        // Required for reproducible F-Droid / IzzyOnDroid builds (no encrypted Play metadata block)
        includeInApk = false
        includeInBundle = false
    }

    sourceSets {
        getByName("androidTest").assets.srcDirs("$projectDir/schemas")
    }

    var releaseSigningConfigured = false
    if (hasEnvSigning) {
        val store = resolveStoreFile(envStoreFile!!)
        if (!store.exists()) {
            throw GradleException("SIGNING_STORE_FILE points to missing file: ${store.absolutePath}")
        }
        signingConfigs {
            create("release") {
                storeFile = store
                storePassword = envStorePassword
                keyAlias = envKeyAlias
                keyPassword = envKeyPassword
            }
        }
        releaseSigningConfigured = true
    } else if (hasPropsFile) {
        val keystoreProps = Properties().apply {
            FileInputStream(keystorePropsFile).use { load(it) }
        }
        val propStoreFile = keystoreProps.getProperty("storeFile")?.takeIf { it.isNotBlank() }
        val propStorePass = keystoreProps.getProperty("storePassword")?.takeIf { it.isNotBlank() }
        val propAlias = keystoreProps.getProperty("keyAlias")?.takeIf { it.isNotBlank() }
        val propKeyPass = keystoreProps.getProperty("keyPassword")?.takeIf { it.isNotBlank() }
        if (propStoreFile != null && propStorePass != null && propAlias != null && propKeyPass != null) {
            val store = resolveStoreFile(propStoreFile)
            if (store.exists()) {
                signingConfigs {
                    create("release") {
                        storeFile = store
                        storePassword = propStorePass
                        keyAlias = propAlias
                        keyPassword = propKeyPass
                    }
                }
                releaseSigningConfigured = true
            }
        }
    }

    if (isCi && releaseTaskRequested && !releaseSigningConfigured) {
        throw GradleException(
            "Release signing credentials are missing on CI. Set SIGNING_STORE_FILE, " +
                "SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS and SIGNING_KEY_PASSWORD."
        )
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val defaultReleaseAbis = if (bundleTaskRequested) {
                listOf("arm64-v8a", "armeabi-v7a")
            } else {
                listOf("arm64-v8a")
            }
            val configuredAbis = (project.findProperty("releaseAbis") as String?)
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.takeIf { it.isNotEmpty() }
                ?: defaultReleaseAbis
            ndk {
                abiFilters += configuredAbis
            }
            signingConfig = if (releaseSigningConfigured) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    lint {
        abortOnError = true
        error += "NewApi"
        disable += "ChromeOsAbiSupport"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs {
            // Deflate-compress native .so libraries inside the APK (cuts ML Kit native footprint by ~60%)
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/*.version",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json"
            )
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

tasks.withType<org.gradle.api.tasks.bundling.AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.profileinstaller)

    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.exifinterface)
    implementation(libs.onnxruntime.android)

    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
    testImplementation(libs.xerial.sqlite.jdbc)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
}

configurations.matching { it.name.contains("AndroidTest") }.configureEach {
    resolutionStrategy.force(
        "org.jetbrains.kotlinx:kotlinx-serialization-core:1.8.1",
        "org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.8.1",
        "org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1",
        "org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.8.1"
    )
}

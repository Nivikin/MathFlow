import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mathflow.cas.poc"
    testBuildType = "release"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.mathflow.cas.poc"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-poc"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources { excludes += setOf("graphml.xsd", "xlink.xsd", "viz.xsd", "gexf.xsd") } }
    buildTypes {
        debug { isMinifyEnabled = false }
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            testProguardFiles("android-test-proguard-rules.pro")
        }
    }
}

dependencies {
    implementation("org.matheclipse:matheclipse-core:3.2.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

// Reproducible inventory of the exact selected release APK runtime artifacts (including hashes).
tasks.register("exportReleaseRuntimeInventory") {
    doLast {
        val artifacts = configurations.getByName("releaseRuntimeClasspath")
            .resolvedConfiguration.resolvedArtifacts
            .sortedBy { "${it.moduleVersion.id.group}:${it.name}:${it.moduleVersion.id.version}" }
        val rows = artifacts.map { artifact ->
            val id = artifact.moduleVersion.id
            val jar = artifact.file
            val hash = MessageDigest.getInstance("SHA-256")
                .digest(jar.readBytes()).joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
            "${id.group}\t${id.name}\t${id.version}\t${jar.length()}\t$hash\t${jar.name}\t${artifact.name}"
        }
        val output = rootProject.projectDir.parentFile.parentFile.resolve("docs/sbom/symja-3.2.0-runtime.tsv")
        output.parentFile.mkdirs()
        output.writeText("group\tartifact\tversion\tbytes\tsha256\tjarFileName\tselectedArtifactName\n${rows.joinToString("\n")}\n")
        logger.lifecycle("Exported ${rows.size} resolved release runtime artifacts to $output")
    }
}





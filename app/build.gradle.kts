import java.util.Properties

plugins {
    id("com.android.application")
    // Kotlin compiles via AGP 9's built-in Kotlin support; the compose
    // compiler plugin (declared 2.3.21 in the root build) aligns KGP.
    id("org.jetbrains.kotlin.plugin.compose")
    id("androidx.baselineprofile")
}

// Nothing Glyph Matrix SDK is optional and never redistributed with this repo:
// it is bundled only when glyph-matrix-sdk-2.0.aar (from Nothing's GDK) sits
// in app/libs/. Without it the rear-panel adapter compiles to a no-op stub.
val glyphAar = file("libs/glyph-matrix-sdk-2.0.aar")
val hasGlyphSdk = glyphAar.exists()

android {
    namespace = "dev.lobha.remapper"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.lobha.remapper"
        minSdk = 30
        targetSdk = 34
        versionCode = 17
        versionName = "2.6"
        // Nothing Glyph API key: inject a production key (Nothing developer
        // programme) with -PnothingKey=... at release time; the shipped
        // default is the SDK sample's "test" value, which needs no key on
        // Phone (3) / Android 16+ targets.
        manifestPlaceholders["nothingKey"] =
            project.findProperty("nothingKey")?.toString() ?: "test"
    }

    sourceSets {
        getByName("main") {
            java.directories.clear()
            java.directories += "src/main/java"
            // Built-in Kotlin only honors the kotlin source set for Kotlin
            // directories (no java/kotlin sync), so list all of them there.
            kotlin.directories.clear()
            kotlin.directories += "src/main/java"
            kotlin.directories += if (hasGlyphSdk) "src/glyph/java" else "src/noglyph/java"
        }
    }

    // Release signing material lives outside the repository. Point
    // REMAPPER_KEYSTORE_PROPERTIES at a properties file containing storeFile,
    // storePassword, keyAlias and keyPassword.
    val keystoreProperties = Properties()
    val keystorePropertiesPath = System.getenv("REMAPPER_KEYSTORE_PROPERTIES")
    if (!keystorePropertiesPath.isNullOrBlank()) {
        val propertiesFile = file(keystorePropertiesPath)
        if (propertiesFile.exists()) {
            propertiesFile.inputStream().use { keystoreProperties.load(it) }
        }
    }
    val releaseStoreFile = keystoreProperties.getProperty("storeFile")

    signingConfigs {
        create("release") {
            if (releaseStoreFile != null) {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (releaseStoreFile != null) {
                signingConfigs.getByName("release")
            } else {
                null
            }
        }
    }

    packaging {
        resources.excludes += listOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/*.version",
            "/kotlin/**",
            "/DebugProbesKt.bin",
            "/META-INF/*.kotlin_module",
        )
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// Generated baseline profile is committed in src/main (mergeIntoMain) so
// release builds ship it without re-running the device generation.
baselineProfile {
    mergeIntoMain = true
    saveInSrc = true
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Nothing Glyph Matrix SDK (proprietary EULA, non-commercial): optional,
    // bundled only when app/libs/glyph-matrix-sdk-2.0.aar is present locally.
    if (hasGlyphSdk) {
        implementation(files(glyphAar))
    }

    baselineProfile(project(":benchmark"))

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

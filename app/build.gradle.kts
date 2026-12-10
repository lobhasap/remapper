import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.lobha.remapper"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.lobha.remapper"
        minSdk = 30
        targetSdk = 34
        versionCode = 13
        versionName = "2.2"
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

    kotlinOptions {
        jvmTarget = "17"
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
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Nothing Glyph Matrix SDK (proprietary EULA, non-commercial): official kit AAR.
    implementation(files("libs/glyph-matrix-sdk-2.0.aar"))

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

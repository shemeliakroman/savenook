import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.shemeliak.ytdownloader"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.shemeliak.ytdownloader"
        minSdk = 24
        targetSdk = 35
        versionCode = 350
        versionName = "3.5.0"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }

    val ksPath = System.getenv("YTD_KEYSTORE")
    val ksFile = if (!ksPath.isNullOrBlank()) File(ksPath) else null
    signingConfigs {
        if (ksFile != null && ksFile.exists()) {
            create("release") {
                storeFile = ksFile
                storePassword = System.getenv("YTD_KEYSTORE_PASS") ?: "ytdownloader"
                keyAlias = System.getenv("YTD_KEY_ALIAS") ?: "ytdkey"
                keyPassword = System.getenv("YTD_KEY_PASS") ?: "ytdownloader"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (ksFile != null && ksFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
            excludes += listOf("**/x86/**", "**/x86_64/**")
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.documentfile:documentfile:1.0.1")

    val ytdlVer = "0.18.1"
    implementation("io.github.junkfood02.youtubedl-android:library:$ytdlVer")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$ytdlVer")

    val media3Ver = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3Ver")
    implementation("androidx.media3:media3-ui:$media3Ver")
    implementation("androidx.media3:media3-session:$media3Ver")
}

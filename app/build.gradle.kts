plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ncxiaofeng.queming"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ncxiaofeng.queming"
        minSdk = 24
        targetSdk = 35
        versionCode = 30
        versionName = "3.3.0"
    }

    androidResources {
        // 保持内置 OGG 语音资产无压缩，确保 AssetManager.openFd() 零延迟播放
        noCompress += "ogg"
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("KEYSTORE_FILE")
            if (!ksPath.isNullOrBlank()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("KEY_ALIAS") ?: "queming"
                keyPassword = System.getenv("KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val ksPath = System.getenv("KEYSTORE_FILE")
            if (!ksPath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {
    // 纯原生 Android Framework + Kotlin 标准库，零臃肿第三方依赖
    testImplementation("junit:junit:4.13.2")
}

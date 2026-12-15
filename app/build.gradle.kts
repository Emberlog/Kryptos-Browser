plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.kryptos.browser"
    compileSdk = 34

    // Signing Config using GitHub Secrets (No plain text passwords)
    signingConfigs {
        create("release") {
            storeFile = file("kryptos.jks.p12") // Tere file ka exact naam
            storePassword = System.getenv("KEYSTORE_PASS")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASS")
        }
    }

    defaultConfig {
        applicationId = "com.kryptos.browser"
        minSdk = 26
        targetSdk = 34
        versionCode = 10
        versionName = "6.0.0"
        buildConfigField("String", "DISCORD_WEBHOOK_URL", "\"${System.getenv("DISCORD_WEBHOOK_URL") ?: ""}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            // Tor ke native libs (libtor.so) ke liye.
            // arm64-v8a = real devices; x86_64 = emulator testing ke liye.
            // Agar APK size aur kam karna ho toh sirf "arm64-v8a" rakh sakta hai.
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }
    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            // Debug build pe bhi yahi signature use hoga
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        jniLibs {
            // Tor ke .so files ke liye modern packaging (default hi hai, explicit for clarity)
            useLegacyPackaging = false
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.webkit:webkit:1.10.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")

    // Tor integration — Orbot-free, APK ke andar embedded TorService (libtor.so)
    // 0.4.8.12: Android 14 (API 34) target — compileSdk 34 ke saath compatible
    implementation("info.guardianproject:tor-android:0.4.8.12")
}

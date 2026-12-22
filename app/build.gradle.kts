plugins {
    id("com.android.application")
}

val releaseStorePath = System.getenv("VCS_RELEASE_KEYSTORE_PATH")
val releaseStorePassword = System.getenv("VCS_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = System.getenv("VCS_RELEASE_KEY_ALIAS")
val releaseKeyPassword = System.getenv("VCS_RELEASE_KEY_PASSWORD")
val releaseSigningReady = listOf(releaseStorePath, releaseStorePassword, releaseKeyAlias, releaseKeyPassword).all { !it.isNullOrBlank() }

android {
    signingConfigs {
        create("release") {
            if (releaseSigningReady) {
                storeFile = file(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            if (releaseSigningReady) signingConfig = signingConfigs.getByName("release")
        }
    }

    namespace = "com.personal.aivideostudio"
    compileSdk = 37
    compileSdkMinor = 0

    defaultConfig {
        applicationId = "com.personal.aivideostudio"
        minSdk = 26
        targetSdk = 35
        versionCode = 120182
        versionName = "1.2.182"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.10.0")

    implementation("androidx.media3:media3-common:1.11.1")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-effect:1.11.1")
    implementation("androidx.media3:media3-transformer:1.11.1")
    implementation("cn.enaium.rnnoise:rnnoise-kmp:1.0.2-fixed.0.2.0")
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

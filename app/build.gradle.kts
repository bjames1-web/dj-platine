plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.bjames.djplatine"
    compileSdk = 35

    // Release signing comes only from the environment (CI secrets): no key or
    // password lives in the repository. A stable key is what lets each build
    // install over the last; without one the build falls back to a debug key.
    val keystorePath = System.getenv("DJP_KEYSTORE_FILE")?.takeIf { it.isNotBlank() && file(it).exists() }

    // CI supplies the run number so each APK is a distinct, newer version.
    val ciRunNumber = (System.getenv("BUILD_NUMBER") ?: "0").toIntOrNull() ?: 0
    val gitSha = System.getenv("BUILD_COMMIT")?.takeIf { it.isNotBlank() }?.take(7) ?: "local"

    defaultConfig {
        applicationId = "com.bjames.djplatine"
        minSdk = 26
        targetSdk = 35
        versionCode = 1 + ciRunNumber
        versionName = if (ciRunNumber > 0) "1.0 (build $ciRunNumber)" else "1.0"
        buildConfigField("String", "GIT_SHA", "\"$gitSha\"")
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("DJP_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DJP_KEY_ALIAS")
                keyPassword = System.getenv("DJP_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (keystorePath != null) "release" else "debug")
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
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime)
}

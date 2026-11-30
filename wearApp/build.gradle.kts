plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Galaxy Watch (Wear OS) uygulaması. Telefondaki Ruz ile aynı uygulama kimliği ve imza:
// saat ile telefon ancak böyle birbirini tanır (Wear Data Layer).
val keystorePath: String? = System.getenv("RUZ_KEYSTORE")
val keystorePassword: String? = System.getenv("RUZ_KEYSTORE_PASSWORD")
val hasReleaseKey = !keystorePath.isNullOrBlank() && !keystorePassword.isNullOrBlank()
val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.talha.ruz.wear"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.talha.ruz"
        // Wear OS 4 ve üstü (Galaxy Watch 8: Wear OS 6)
        minSdk = 33
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = runNumber
        versionName = "0.1.$runNumber"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("ruz") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                storeType = "pkcs12"
                keyAlias = "ruz"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("ruz") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.play.services.wearable)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.complications.source)
    implementation(libs.wear.input)
    implementation(libs.androidx.concurrent.futures)
}

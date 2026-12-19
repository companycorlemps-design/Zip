plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ccl.pos"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ccl.pos"
        minSdk = 24            // Android 7.0+ (Sunmi V2 = 7.1.1, Q2i = 8.1.0)
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        // Kite paj la chaje:
        //   ""  -> itilize app/src/main/assets/index.html (anbake nan APK)
        //   "https://..." -> chaje paj la soti sou sèvè ou (mizajou san rebati APK)
        buildConfigField("String", "START_URL", "\"\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug") // chanje pou yon vrè kle siyati si w pibliye
        }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.webkit:webkit:1.8.0")
    // Enprimant entegre SUNMI (V1/V2/...). Verifye dènye vèsyon nan dokimantasyon Sunmi si bezwen.
    implementation("com.sunmi:printerlibrary:1.0.18")
}

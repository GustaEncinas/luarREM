plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.smartalarm.watch"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.smartalarm.watch"
        minSdk = 36 // Galaxy Watch 8 = Wear OS 6 = API 36; single-device personal app
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.wear.compose:compose-material3:1.7.2")
    testImplementation("junit:junit:4.13.2")
}

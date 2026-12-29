plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

android {
    namespace = "br.com.xwatch.xs1"
    compileSdk = 35
    defaultConfig {
        applicationId = "br.com.xwatch.xs1"
        minSdk = 26
        targetSdk = 35
        versionCode = providers.gradleProperty("releaseCode").orNull?.toInt() ?: 13
        versionName = providers.gradleProperty("releaseVersion").orNull ?: "0.1.0-beta.11"
    }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    signingConfigs {
        create("publication") {
            val path = System.getenv("ANDROID_KEYSTORE_PATH")
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("release") {
            if (!System.getenv("ANDROID_KEYSTORE_PATH").isNullOrBlank()) signingConfig = signingConfigs.getByName("publication")
            isMinifyEnabled = false
        }
    }
}
dependencies {
    implementation("androidx.core:core:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

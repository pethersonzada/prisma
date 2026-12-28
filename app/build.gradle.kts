plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "br.com.xwatch.xs1"
    compileSdk = 35
    defaultConfig { applicationId = "br.com.xwatch.xs1"; minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "0.1.0-beta.1" }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("androidx.core:core:1.15.0") }

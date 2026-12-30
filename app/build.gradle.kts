plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.belgindo.jp"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.belgindo.jp"
        minSdk = 24
        targetSdk = 34
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = "1.0.$versionCode"
    }
    signingConfigs {
        create("rilis") {
            storeFile = file(System.getenv("KEYSTORE_FILE") ?: "release.jks")
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "belgindo"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.getByName("rilis") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("androidx.drawerlayout:drawerlayout:1.2.0") }

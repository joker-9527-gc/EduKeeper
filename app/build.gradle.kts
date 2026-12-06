plugins {
    id("com.android.application")
}
android {
    namespace = "com.bt007.edukeeper"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.bt007.edukeeper"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "1.2"
    }
    buildTypes {
        release { isMinifyEnabled = false }
        debug { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

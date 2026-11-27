plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.kerohazem.routerguard"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.kerohazem.routerguard"
        minSdk = 24
        targetSdk = 34
        versionCode = 17
        versionName = "2.7"
    }
    signingConfigs {
        create("kero") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "kerorouter"
            keyPassword = "android"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("kero") }
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

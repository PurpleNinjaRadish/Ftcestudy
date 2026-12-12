plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mrt.doomscrollstudy"   // shared code package for both apps
    compileSdk = 34
    defaultConfig {
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "2.0"
    }
    buildFeatures { buildConfig = true }

    // One codebase, two apps. Everything in src/main is shared, so a fix lands in both.
    flavorDimensions += "product"
    productFlavors {
        create("ftce") {
            dimension = "product"
            applicationId = "com.mrt.ftcestudy"
            resValue("string", "app_name", "FTCE Study")
            buildConfigField("boolean", "FAMILY", "false")
        }
        create("family") {
            dimension = "product"
            applicationId = "com.mrt.studylock"
            resValue("string", "app_name", "StudyLock")
            buildConfigField("boolean", "FAMILY", "true")
        }
    }
    // FTCE Study bundles the same Study Time web app that is published as the artifact.
    sourceSets["ftce"].assets.srcDir("../../web")

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

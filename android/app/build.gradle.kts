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
        // Commit the APK was built from, shown in problem reports.
        buildConfigField("String", "BUILD", "\"${(System.getenv("GITHUB_SHA") ?: "dev").take(7)}\"")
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
        // RBT Study: test app for the RBT exam and the APF 40-hour course. Same code; Study Time shows only RBT.
        // In FTCE Study, RBT stays hidden until it is turned on (type RBT in the exam search).
        create("rbt") {
            dimension = "product"
            applicationId = "com.mrt.rbtstudy"
            resValue("string", "app_name", "RBT Study")
            buildConfigField("boolean", "FAMILY", "false")
        }
        create("family") {
            dimension = "product"
            applicationId = "com.mrt.studylock"
            resValue("string", "app_name", "StudyLock")
            buildConfigField("boolean", "FAMILY", "true")
        }
    }
    // Both apps bundle web/: FTCE Study runs the Study Time web app (index.html); both show help.html,
    // the help pages built from docs/wiki by tools/build-help.py.
    sourceSets["main"].assets.srcDir("../../web")

    // One permanent key (from the repo secret SIGNING_KEYSTORE_B64) so new builds install over old ones.
    // Without the secret, builds fall back to a throwaway debug key and need an uninstall first.
    val ksPath = System.getenv("SIGNING_KEYSTORE")
    signingConfigs {
        create("shared") {
            if (ksPath != null) {
                storeFile = file(ksPath)
                storePassword = System.getenv("SIGNING_PASSWORD")
                keyAlias = "study"
                keyPassword = System.getenv("SIGNING_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            if (ksPath != null) signingConfig = signingConfigs.getByName("shared")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (ksPath != null) "shared" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

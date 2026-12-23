plugins {
    id("com.android.application")
}

android {
    namespace = "gr.apa.assistant"
    compileSdk = 36
    testOptions { unitTests.isReturnDefaultValues = true }
    buildFeatures { buildConfig = true } // BuildConfig.DEBUG gates Dlog

    // Lint's release check needs a download; builds here are offline.
    lint { checkReleaseBuilds = false }

    // Sideloaded on one tablet: this computer's debug key signs it, so updates install over earlier builds.
    buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("debug") } }

    defaultConfig {
        applicationId = "gr.apa.assistant"
        minSdk = 34
        targetSdk = 36
        versionCode = 9
        versionName = "1.4.3"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

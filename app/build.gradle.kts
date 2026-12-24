plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.jed_smallwood.plainrdp"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    // Keep these the same as in native/build-deps.sh.
    ndkVersion = "29.0.14206865"
    externalNativeBuild {
        cmake {
            path = file("../native/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    defaultConfig {
        // Can never change once the app is on Google Play.
        applicationId = "io.github.jed_smallwood.plainrdp"
        // Android 11. Raising this drops the Fire Max 11.
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    testImplementation(libs.junit)
    // Android has this built in, but unit tests only get stubs of it.
    testImplementation(libs.json)
}

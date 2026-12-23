buildscript {
    dependencies {
        // The Android plugin compiles Kotlin itself; this keeps its Kotlin
        // the same version as the Compose compiler plugin.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

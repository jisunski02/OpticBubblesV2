import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Shared test fixtures (synthetic answer sheets). Only test source sets depend on this module.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
}

kotlin {
    jvm("desktop")
    iosArm64()
    iosSimulatorArm64()

    android {
        namespace = "dev.jaysonguillen.opticbubbles.core.testing"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core:scan"))
        }
    }
}

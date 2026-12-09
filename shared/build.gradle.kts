import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    jvm("desktop")

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
            // The database driver is built on the phone's own SQLite, which the app has to link in.
            linkerOpts("-lsqlite3")
        }
    }
    
    android {
       namespace = "dev.jaysonguillen.opticbubbles.shared"
       compileSdk = libs.versions.android.compileSdk.get().toInt()
       minSdk = libs.versions.android.minSdk.get().toInt()
    
       compilerOptions {
           jvmTarget = JvmTarget.JVM_11
       }
       androidResources {
           enable = true
       }
       withHostTest {
           isIncludeAndroidResources = true
       }
       withDeviceTestBuilder {
           sourceSetTreeName = "test"
       }.configure {
           instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
       }
    }
    
    sourceSets {
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.compose.uiTooling)
            implementation(libs.androidx.activity.compose)
        }
        iosMain.dependencies {
        }
        iosTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.ktor.client.mock)
            implementation(libs.sqldelight.jvmDriver)
            implementation(libs.kotlinx.coroutines.test)
        }
        commonMain.dependencies {
            api(project(":core:sheet"))
            api(libs.koin.core)
            api(libs.koin.compose)
            implementation(libs.androidx.navigation.compose)
            implementation(libs.kotlinx.serialization.json)
            api(project(":core:data"))
            api(project(":core:scan"))
            api(project(":core:ui"))
            api(project(":feature:subjects"))
            api(project(":feature:board"))
            api(project(":feature:scan"))
            api(project(":feature:generator"))
            api(project(":feature:data"))
            api(project(":feature:account"))
            api(project(":feature:school"))
            api(project(":core:network"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.iconsExtended)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
        }
        val desktopTest by getting {
            dependencies {
                @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
                implementation(compose.desktop.currentOs)
                implementation(libs.ktor.client.mock)
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(project(":core:testing"))
        }
    }
}


dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)
}
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    jvm()

    sourceSets {
        jvmMain.dependencies {
            implementation(project(":shared"))
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
        }
    }
}

compose.desktop {
    application {
        mainClass = "dev.jaysonguillen.opticbubbles.desktop.MainKt"

        nativeDistributions {
            // An .msi is only produced when this is built on Windows; .dmg and .deb build on macOS and Linux.
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "OpticBubbles"
            packageVersion = "1.0.0"
            description = "Bubble answer sheets: generate, scan and score."
            // The packaged app runs on a trimmed Java runtime; these are the extra modules the database and PDF code need.
            modules("java.instrument", "java.sql", "jdk.unsupported")
        }
    }
}

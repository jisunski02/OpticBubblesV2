rootProject.name = "OpticBubbles"

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(":androidApp")
include(":shared")
include(":desktopApp")
include(":core:sheet")
include(":core:data")
include(":core:ui")
include(":core:network")
include(":core:scan")
include(":core:testing")
include(":feature:subjects")
include(":feature:board")
include(":feature:scan")
include(":feature:generator")
include(":feature:data")
include(":feature:account")
include(":feature:school")

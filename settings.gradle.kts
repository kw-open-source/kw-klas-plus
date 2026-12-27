rootProject.name = "kw-klas-plus"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("android.arch")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.android.support")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("android.arch")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.android.support")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        maven {
            url = uri("https://jitpack.io")
            content { includeModule("com.github.androidmads", "QRGenerator") }
        }
    }
}

include(":androidApp")
include(":shared")

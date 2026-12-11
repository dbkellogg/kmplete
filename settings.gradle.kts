rootProject.name = "kmplete"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":kmplete-core")
include(":kmplete-storage")
include(":kmplete-biometrics")
include(":kmplete-permissions")
include(":kmplete-controls")
include(":kmplete-push")
include(":sample:shared")
include(":sample:androidApp")

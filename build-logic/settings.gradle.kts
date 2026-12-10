rootProject.name = "build-logic"

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

// The Kmplete plugin itself, built from source, so the sample uses it on the same
// classpath as every other plugin here (two copies of KGP break the build).
includeBuild("../kmplete-gradle-plugin")

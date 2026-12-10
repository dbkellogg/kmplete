// The Kmplete Gradle plugin, an included build so the sample can apply it by id
// (see the root settings.gradle.kts) and so it publishes on its own.
rootProject.name = "kmplete-gradle-plugin"

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
    }
}

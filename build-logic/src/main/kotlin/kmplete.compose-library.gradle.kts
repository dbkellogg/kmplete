// A published Kmplete module with Compose UI in it: the library setup plus the
// Compose compiler. Not the Compose Multiplatform plugin: these modules take
// Compose from the version catalog and have no Compose resources, and that
// plugin's resource task for Android device tests breaks with the Android KMP
// library plugin.
plugins {
    id("kmplete.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

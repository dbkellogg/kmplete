plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.gradlePlugin.android)
    implementation(libs.gradlePlugin.kotlin)
    implementation(libs.gradlePlugin.composeCompiler)
    implementation(libs.gradlePlugin.compose)
    implementation(libs.gradlePlugin.mavenPublish)
    // Lets the precompiled script plugins read the version catalog as `libs`.
    implementation(files(libs.javaClass.superclass.protectionDomain.codeSource.location))
}

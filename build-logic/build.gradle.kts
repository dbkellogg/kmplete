plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.gradlePlugin.android)
    implementation(libs.gradlePlugin.kotlin)
    implementation(libs.gradlePlugin.composeCompiler)
    implementation(libs.gradlePlugin.compose)
    implementation(libs.gradlePlugin.mavenPublish)
    implementation(libs.gradlePlugin.googleServices)
    implementation("io.github.dbkellogg:kmplete-gradle-plugin")
    // Lets the precompiled script plugins read the version catalog as `libs`.
    implementation(files(libs.javaClass.superclass.protectionDomain.codeSource.location))
}

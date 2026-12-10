import java.util.Properties

plugins {
    `kotlin-dsl`
    alias(libs.plugins.pluginPublish)
}

// One version for everything Kmplete publishes: the root gradle.properties.
val rootProperties = Properties().apply { file("../gradle.properties").reader().use(::load) }
group = rootProperties.getProperty("GROUP")
version = rootProperties.getProperty("VERSION_NAME")

dependencies {
    // Only the public variant API: the app's own AGP is used at run time.
    compileOnly(libs.gradlePlugin.androidApi)

    testImplementation(kotlin("test"))
    testImplementation(gradleTestKit())
}

// The functional tests build real KMP + Android projects. The plugin under test
// has to see AGP's classes, so AGP and KGP go on the injected classpath too.
val testPluginClasspath = configurations.create("testPluginClasspath")
dependencies {
    "testPluginClasspath"(libs.gradlePlugin.android)
    "testPluginClasspath"(libs.gradlePlugin.kotlin)
}
tasks.pluginUnderTestMetadata {
    pluginClasspath.from(testPluginClasspath)
}

tasks.test {
    useJUnitPlatform()
    // Functional tests build Android projects; they find the SDK here.
    systemProperty("kmplete.androidSdk", System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT") ?: "")
    systemProperty("kmplete.kotlinVersion", libs.versions.kotlin.get())
    systemProperty("kmplete.compileSdk", libs.versions.android.compileSdk.get())
    maxHeapSize = "2g"
}

gradlePlugin {
    website = "https://github.com/dbkellogg/kmplete"
    vcsUrl = "https://github.com/dbkellogg/kmplete"
    plugins {
        create("kmplete") {
            id = "io.github.dbkellogg.kmplete"
            implementationClass = "io.github.dbkellogg.kmplete.gradle.KmpletePlugin"
            displayName = "Kmplete"
            description =
                "Declare a Kotlin Multiplatform app's permissions once: writes the Android manifest " +
                "entries and Info.plist keys, and fails the build when a Kmplete module's needs are missing."
            tags = listOf("kotlin-multiplatform", "android", "ios", "permissions", "info-plist")
        }
    }
}

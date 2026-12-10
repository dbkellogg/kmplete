package io.github.dbkellogg.kmplete.gradle

import org.gradle.testkit.runner.GradleRunner
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A real app build: a module that publishes a needs file the way build-logic does,
 * a shared KMP module with the `kmplete { }` block, and an Android app.
 *
 * Needs the Android SDK (ANDROID_HOME); the iOS tasks only read files, so this
 * runs on any OS.
 */
class FunctionalTest {
    private val sdk = System.getProperty("kmplete.androidSdk").orEmpty()
    private val kotlin = System.getProperty("kmplete.kotlinVersion")
    private val compileSdk = System.getProperty("kmplete.compileSdk")

    private val baseInfoPlist =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
        <plist version="1.0">
        <dict>
        	<key>CFBundleName</key>
        	<string>App</string>
        	<key>NSMicrophoneUsageDescription</key>
        	<string>Left from when the app recorded audio.</string>
        </dict>
        </plist>

        """.trimIndent()

    private fun project(block: String): File {
        require(sdk.isNotEmpty()) { "Set ANDROID_HOME: the functional tests build Android projects" }
        val dir = Files.createTempDirectory("kmplete-functional").toFile()
        fun write(
            path: String,
            text: String,
        ) = File(dir, path).apply { parentFile.mkdirs() }.writeText(text.trimIndent() + "\n")

        write("local.properties", "sdk.dir=${sdk.replace("\\", "\\\\").replace(":", "\\:")}")
        write(
            "gradle.properties",
            """
            org.gradle.jvmargs=-Xmx2g
            org.gradle.configuration-cache=true
            android.useAndroidX=true
            kotlin.native.ignoreDisabledTargets=true
            """,
        )
        write(
            "settings.gradle.kts",
            """
            dependencyResolutionManagement { repositories { google(); mavenCentral() } }
            rootProject.name = "functional"
            include(":feature", ":shared", ":app")
            """,
        )
        // Every plugin on one classpath (the injected one), as in a real app.
        write(
            "build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform") apply false
                id("com.android.kotlin.multiplatform.library") apply false
                id("com.android.application") apply false
                id("io.github.dbkellogg.kmplete") apply false
            }
            """,
        )
        // Publishes its needs exactly as build-logic's kmplete.library does.
        write(
            "feature/build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("com.android.kotlin.multiplatform.library")
            }
            kotlin {
                android { namespace = "com.example.feature"; compileSdk = $compileSdk; minSdk = 24 }
                iosSimulatorArm64()
            }
            val needsElements = configurations.consumable("kmpleteNeedsElements") {
                attributes {
                    attribute(Attribute.of("io.github.dbkellogg.kmplete.needs", String::class.java), "v1")
                    attribute(Usage.USAGE_ATTRIBUTE, objects.named("kmplete-needs"))
                    attribute(Category.CATEGORY_ATTRIBUTE, objects.named("kmplete-needs"))
                }
                outgoing.artifact(layout.projectDirectory.file("kmplete-needs.json"))
            }
            """,
        )
        File(dir, "feature/kmplete-needs.json").writeText(File("../kmplete-permissions/kmplete-needs.json").readText())
        write(
            "shared/build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("com.android.kotlin.multiplatform.library")
                id("io.github.dbkellogg.kmplete")
            }
            kotlin {
                android { namespace = "com.example.shared"; compileSdk = $compileSdk; minSdk = 24 }
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies { implementation(project(":feature")) }
            }
            kmplete {
            $block
                ios { infoPlist = file("../iosApp/Info.plist") }
            }
            """,
        )
        write(
            "app/build.gradle.kts",
            """
            plugins { id("com.android.application") }
            android {
                namespace = "com.example.app"
                compileSdk = $compileSdk
                defaultConfig { minSdk = 24 }
            }
            dependencies { implementation(project(":shared")) }
            """,
        )
        write("app/src/main/AndroidManifest.xml", """<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application /></manifest>""")
        File(dir, "iosApp").mkdirs()
        File(dir, "iosApp/Info.plist").writeText(baseInfoPlist)
        return dir
    }

    private fun runner(
        dir: File,
        vararg args: String,
    ) = GradleRunner
        .create()
        .withProjectDir(dir)
        .withPluginClasspath()
        .withArguments(*args, "--stacktrace")
        .forwardOutput()

    private val block =
        """
            permissions {
                camera("Scan receipts.")
                location(whenInUse = "Find pros near you.")
                photos("Attach photos.")
            }
        """

    @Test
    fun `writes the manifest and Info plist, then checks them`() {
        val dir = project(block)
        runner(dir, ":app:processDebugMainManifest", ":shared:kmpleteSyncIos").build()

        val manifest =
            File(dir, "app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml").readText()
        listOf("CAMERA", "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "READ_MEDIA_IMAGES").forEach {
            assertContains(manifest, "android.permission.$it")
        }
        assertContains(manifest, "android:maxSdkVersion=\"32\"")
        assertFalse("ACCESS_BACKGROUND_LOCATION" in manifest)

        val plist = File(dir, "iosApp/Info.plist").readText()
        assertContains(plist, "<key>NSCameraUsageDescription</key>\n\t<string>Scan receipts.</string>")
        assertContains(plist, "<key>CFBundleName</key>")
        // The microphone is a known key the block doesn't turn on: removed.
        assertFalse("NSMicrophoneUsageDescription" in plist)

        // Up to date: the check passes, and a second sync changes nothing.
        runner(dir, ":shared:kmpleteCheckIos").build()
        runner(dir, ":shared:kmpleteSyncIos").build()
        assertEquals(plist, File(dir, "iosApp/Info.plist").readText())

        // Edited by hand: check fails, naming the key and the fix.
        File(dir, "iosApp/Info.plist").writeText(plist.replace("Scan receipts.", "Something else"))
        val stale = runner(dir, ":shared:kmpleteCheckIos").buildAndFail()
        assertContains(stale.output, "is out of date (change NSCameraUsageDescription)")
        assertContains(stale.output, "Run ./gradlew :shared:kmpleteSyncIos")
    }

    @Test
    fun `a needed text that is missing fails the build with the fix`() {
        val dir = project("""    feature("camera")""")
        val result = runner(dir, ":shared:kmpleteSyncIos").buildAndFail()
        assertContains(
            result.output,
            "kmplete-permissions needs the text iOS shows for NSCameraUsageDescription: kmplete { permissions { camera(\"…\") } }",
        )
        assertTrue(File(dir, "iosApp/Info.plist").readText() == baseInfoPlist)
    }
}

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

    private fun project(
        block: String,
        needs: String = "../kmplete-permissions/kmplete-needs.json",
    ): File {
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
        File(dir, "feature/kmplete-needs.json").writeText(File(needs).readText())
        writeShared(dir, block)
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

    /** The shared module, with [block] inside `kmplete { }`; [withFeature] false drops the dependency. */
    private fun writeShared(
        dir: File,
        block: String,
        withFeature: Boolean = true,
    ) {
        val dependency = if (withFeature) "sourceSets.commonMain.dependencies { implementation(project(\":feature\")) }" else ""
        File(dir, "shared/build.gradle.kts").apply { parentFile.mkdirs() }.writeText(
            """
            |plugins {
            |    id("org.jetbrains.kotlin.multiplatform")
            |    id("com.android.kotlin.multiplatform.library")
            |    id("io.github.dbkellogg.kmplete")
            |}
            |kotlin {
            |    android { namespace = "com.example.shared"; compileSdk = $compileSdk; minSdk = 24 }
            |    iosSimulatorArm64()
            |    $dependency
            |}
            |kmplete {
            |$block
            |    ios { infoPlist = file("../iosApp/Info.plist") }
            |}
            |
            """.trimMargin(),
        )
    }

    private fun plist(dir: File) = File(dir, "iosApp/Info.plist").readText()

    private fun keys(dir: File) = KeysFile.parse(File(dir, "shared/kmplete-info-plist-keys.txt").readText())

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
                camera("Scan documents.")
                location(whenInUse = "Show places near you.")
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
        assertContains(plist, "<key>NSCameraUsageDescription</key>\n\t<string>Scan documents.</string>")
        assertContains(plist, "<key>CFBundleName</key>")
        // The microphone is a known key the block doesn't turn on: removed.
        assertFalse("NSMicrophoneUsageDescription" in plist)
        assertEquals(setOf("NSCameraUsageDescription", "NSLocationWhenInUseUsageDescription", "NSPhotoLibraryUsageDescription"), keys(dir))

        // Up to date: the check passes, and a second sync changes nothing.
        runner(dir, ":shared:kmpleteCheckIos").build()
        runner(dir, ":shared:kmpleteSyncIos").build()
        assertEquals(plist, File(dir, "iosApp/Info.plist").readText())

        // Edited by hand: check fails, naming the key and the fix.
        File(dir, "iosApp/Info.plist").writeText(plist.replace("Scan documents.", "Something else"))
        val stale = runner(dir, ":shared:kmpleteCheckIos").buildAndFail()
        assertContains(stale.output, "Info.plist (change NSCameraUsageDescription)")
        assertContains(stale.output, "Run ./gradlew :shared:kmpleteSyncIos and commit the result")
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

    @Test
    fun `a plist key taken out of the block leaves Info plist, the app's own keys stay`() {
        val dir = project("$block\n    ios { plist(\"UIBackgroundModes\", listOf(\"audio\")) }")
        // The app's own key, which the plugin never wrote.
        File(dir, "iosApp/Info.plist").writeText(plist(dir).replace("<key>CFBundleName</key>", "<key>AppOwn</key>\n\t<true/>\n\t<key>CFBundleName</key>"))
        runner(dir, ":shared:kmpleteSyncIos").build()
        assertContains(plist(dir), "<key>UIBackgroundModes</key>")
        assertTrue("UIBackgroundModes" in keys(dir))

        writeShared(dir, block)
        runner(dir, ":shared:kmpleteSyncIos").build()
        assertFalse("UIBackgroundModes" in plist(dir))
        assertFalse("UIBackgroundModes" in keys(dir))
        assertContains(plist(dir), "<key>AppOwn</key>")
        runner(dir, ":shared:kmpleteCheckIos").build()
    }

    /**
     * A module taken out of the dependencies takes its needs list with it, so its
     * keys are no longer "known": only the key list says the plugin wrote them.
     */
    @Test
    fun `a module removed from the dependencies takes its keys with it, through the key list`() {
        val dir = project(block)
        runner(dir, ":shared:kmpleteSyncIos").build()
        assertContains(plist(dir), "NSCameraUsageDescription")

        // Without the list (deleted), the plugin can't know: the text stays.
        val withoutList = File(dir, "shared/kmplete-info-plist-keys.txt")
        val list = withoutList.readText()
        withoutList.delete()
        writeShared(dir, "", withFeature = false)
        runner(dir, ":shared:kmpleteSyncIos").build()
        assertContains(plist(dir), "NSCameraUsageDescription")

        // With it, the text goes.
        withoutList.writeText(list)
        runner(dir, ":shared:kmpleteSyncIos").build()
        assertFalse("NSCameraUsageDescription" in plist(dir))
        assertEquals(emptySet(), keys(dir))
    }

    @Test
    fun `sync and check in one build, the check sees what the sync wrote`() {
        val dir = project(block)
        runner(dir, ":shared:kmpleteCheckIos", ":shared:kmpleteSyncIos").build()
    }

    @Test
    fun `a missing key list fails the check`() {
        val dir = project(block)
        runner(dir, ":shared:kmpleteSyncIos").build()
        File(dir, "shared/kmplete-info-plist-keys.txt").delete()
        val result = runner(dir, ":shared:kmpleteCheckIos").buildAndFail()
        assertContains(result.output, "kmplete-info-plist-keys.txt (missing)")
    }

    private val pushNeeds = "../kmplete-push/kmplete-needs.json"
    private val entitlementsLine = "\n    ios { entitlements = file(\"../iosApp/App.entitlements\") }"

    private fun entitlements(dir: File) = File(dir, "iosApp/App.entitlements")

    @Test
    fun `push writes the entitlements file and the background mode, and takes the mode back out`() {
        val dir = project("    push(silent = true)$entitlementsLine", needs = pushNeeds)
        runner(dir, ":app:processDebugMainManifest", ":shared:kmpleteSyncIos").build()

        val manifest =
            File(dir, "app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml").readText()
        assertContains(manifest, "android.permission.POST_NOTIFICATIONS")
        assertContains(entitlements(dir).readText(), "<key>aps-environment</key>\n\t<string>development</string>")
        assertContains(plist(dir), "<key>UIBackgroundModes</key>\n\t<array>\n\t\t<string>remote-notification</string>")
        assertEquals(setOf("UIBackgroundModes/remote-notification", "entitlements/aps-environment"), keys(dir))
        runner(dir, ":shared:kmpleteCheckIos").build()

        // Silent push off: the mode goes, the entitlement stays.
        writeShared(dir, "    push()$entitlementsLine")
        val stale = runner(dir, ":shared:kmpleteCheckIos").buildAndFail()
        assertContains(stale.output, "Info.plist (remove UIBackgroundModes)")
        runner(dir, ":shared:kmpleteSyncIos").build()
        assertFalse("UIBackgroundModes" in plist(dir))
        assertContains(entitlements(dir).readText(), "aps-environment")
        assertEquals(setOf("entitlements/aps-environment"), keys(dir))

        // The module dropped: the key list takes the entitlement out too.
        writeShared(dir, entitlementsLine, withFeature = false)
        runner(dir, ":shared:kmpleteSyncIos").build()
        assertFalse("aps-environment" in entitlements(dir).readText())
        runner(dir, ":shared:kmpleteCheckIos").build()
    }

    @Test
    fun `an entitlement edited by hand fails the check`() {
        val dir = project("    push()$entitlementsLine", needs = pushNeeds)
        runner(dir, ":shared:kmpleteSyncIos").build()
        entitlements(dir).writeText(entitlements(dir).readText().replace("development", "production"))
        val result = runner(dir, ":shared:kmpleteCheckIos").buildAndFail()
        assertContains(result.output, "App.entitlements (change aps-environment)")
    }

    @Test
    fun `push without an entitlements file fails, naming the fix`() {
        val dir = project("    push()", needs = pushNeeds)
        val result = runner(dir, ":shared:kmpleteSyncIos").buildAndFail()
        assertContains(result.output, "has no entitlements file: ios { entitlements = file(")
        assertContains(result.output, "CODE_SIGN_ENTITLEMENTS")
    }

    @Test
    fun `push left out of the block fails the Android build too`() {
        val dir = project("", needs = pushNeeds)
        val result = runner(dir, ":app:processDebugMainManifest").buildAndFail()
        assertContains(result.output, "kmplete-push needs \"push\": kmplete { push() }")
    }
}

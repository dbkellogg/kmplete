package io.github.dbkellogg.kmplete.gradle

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PlannerTest {
    /** The real needs files the modules publish. */
    private val permissions = NeedsFormat.read(File("../kmplete-permissions/kmplete-needs.json"))
    private val biometrics = NeedsFormat.read(File("../kmplete-biometrics/kmplete-needs.json"))

    @Test
    fun `turns features into permissions and texts`() {
        val plan =
            Planner.plan(
                listOf(permissions, biometrics),
                mapOf("camera" to "Scan documents.", "photos" to "Attach photos.", "notifications" to "", "faceId" to "Sign in."),
            )
        assertEquals(
            listOf(
                AndroidPermission("android.permission.CAMERA"),
                AndroidPermission("android.permission.POST_NOTIFICATIONS"),
                AndroidPermission("android.permission.READ_EXTERNAL_STORAGE", maxSdk = 32),
                AndroidPermission("android.permission.READ_MEDIA_IMAGES"),
                AndroidPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED"),
            ),
            plan.androidPermissions,
        )
        assertEquals(
            mapOf(
                "NSCameraUsageDescription" to "Scan documents.",
                "NSFaceIDUsageDescription" to "Sign in.",
                "NSPhotoLibraryUsageDescription" to "Attach photos.",
            ),
            plan.iosTexts,
        )
        assertTrue("NSMicrophoneUsageDescription" in plan.knownIosKeys)
    }

    @Test
    fun `a required feature left off fails, naming the fix`() {
        val e = assertFailsWith<KmpleteConfigException> { Planner.plan(listOf(biometrics), emptyMap()) }
        assertEquals(listOf("kmplete-biometrics needs \"faceId\": kmplete { biometrics(\"…\") }"), e.problems)
    }

    @Test
    fun `a feature no module offers fails, listing the modules found`() {
        val e = assertFailsWith<KmpleteConfigException> { Planner.plan(listOf(biometrics), mapOf("faceId" to "x", "camera" to "y")) }
        assertEquals(
            listOf("\"camera\" is turned on, but no Kmplete module in the dependencies offers it (found: kmplete-biometrics)"),
            e.problems,
        )
    }

    @Test
    fun `a missing text and a missing prerequisite are both reported at once`() {
        val e =
            assertFailsWith<KmpleteConfigException> {
                Planner.plan(listOf(permissions), mapOf("camera" to " ", "locationAlways" to "Background."))
            }
        assertEquals(
            listOf(
                "kmplete-permissions needs the text iOS shows for NSCameraUsageDescription: kmplete { permissions { camera(\"…\") } }",
                "\"locationAlways\" needs \"location\" on as well: kmplete { permissions { location(whenInUse = \"…\") } }",
            ),
            e.problems,
        )
    }

    @Test
    fun `the app's own permission without a ceiling lifts the module's ceiling`() {
        val plan =
            Planner.plan(
                listOf(permissions),
                mapOf("photos" to "Photos."),
                extraAndroid = listOf(AndroidPermission("android.permission.READ_EXTERNAL_STORAGE"), AndroidPermission("android.permission.VIBRATE")),
            )
        assertTrue(AndroidPermission("android.permission.READ_EXTERNAL_STORAGE") in plan.androidPermissions)
        assertTrue(AndroidPermission("android.permission.VIBRATE") in plan.androidPermissions)
    }

    @Test
    fun `two modules offering one feature differently is an error`() {
        val other = ModuleNeeds("other", listOf(Feature("camera", "x", iosUsageKey = "SomethingElse")))
        val e = assertFailsWith<KmpleteConfigException> { Planner.plan(listOf(permissions, other), emptyMap()) }
        assertEquals(listOf("kmplete-permissions and other both offer \"camera\", differently"), e.problems)
    }

    @Test
    fun `a newer needs format asks for a newer plugin`() {
        val e = assertFailsWith<IllegalArgumentException> { NeedsFormat.parse("""{"schema": 2, "module": "m"}""", "m.json") }
        assertTrue("update the Kmplete Gradle plugin" in e.message!!)
    }

    /** build-logic publishes the needs variant; its attributes must be the ones the plugin asks for. */
    @Test
    fun `build-logic publishes the variant the plugin looks for`() {
        val script = File("../build-logic/src/main/kotlin/kmplete.library.gradle.kts").readText()
        assertTrue("Attribute.of(\"${NeedsVariant.ATTRIBUTE.name}\", String::class.java), \"${NeedsVariant.VERSION}\")" in script)
        assertEquals(2, Regex("objects.named\\(\"${NeedsVariant.USAGE}\"\\)").findAll(script).count())
    }
}

package io.github.dbkellogg.kmplete.gradle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlistTest {
    /** XcodeGen's Info.plist for the sample, as it wrote it on the Mac. */
    private val xcodegen =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
        <plist version="1.0">
        <dict>
        	<key>CADisableMinimumFrameDurationOnPhone</key>
        	<true/>
        	<key>CFBundleDisplayName</key>
        	<string>Kmplete</string>
        	<key>NSCameraUsageDescription</key>
        	<string>Kmplete asks for the camera to show how permissions work.</string>
        	<key>UILaunchScreen</key>
        	<dict/>
        </dict>
        </plist>

        """.trimIndent()

    @Test
    fun `writes back exactly what Xcode wrote`() {
        assertEquals(xcodegen, Plist.write(Plist.parse(xcodegen, "Info.plist")))
    }

    /**
     * What `plutil -convert xml1` wrote on the Mac for a file with every kind of
     * value: keys sorted by their bytes, & < > escaped and nothing else, data
     * wrapped at 76 columns counting a tab as 8.
     */
    @Test
    fun `matches plutil for every kind of value`() {
        val messy =
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <plist version="1.0"><dict>
              <key>Zeta</key><string>Tom &amp; Jerry &lt;3 "quotes" 'apos' café ☕</string>
              <key>Alpha</key><integer>42</integer>
              <key>Mid</key><real>1.5</real>
              <key>Nested</key><dict><key>y</key><date>2026-12-10T12:00:00Z</date><key>x</key><data>SGVs
              bG8=</data></dict>
              <key>NSZ</key><array><string>a</string><dict><key>b</key><false/><key>a</key><true/></dict><array/></array>
              <!-- dropped, as Xcode drops it -->
              <key>Empty</key><string></string>
            </dict></plist>
            """.trimIndent()
        val expected =
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
            	<key>Alpha</key>
            	<integer>42</integer>
            	<key>Empty</key>
            	<string></string>
            	<key>Mid</key>
            	<real>1.5</real>
            	<key>NSZ</key>
            	<array>
            		<string>a</string>
            		<dict>
            			<key>a</key>
            			<true/>
            			<key>b</key>
            			<false/>
            		</dict>
            		<array/>
            	</array>
            	<key>Nested</key>
            	<dict>
            		<key>x</key>
            		<data>
            		SGVsbG8=
            		</data>
            		<key>y</key>
            		<date>2026-12-10T12:00:00Z</date>
            	</dict>
            	<key>Zeta</key>
            	<string>Tom &amp; Jerry &lt;3 "quotes" 'apos' café ☕</string>
            </dict>
            </plist>

            """.trimIndent()
        assertEquals(expected, Plist.write(Plist.parse(messy, "messy.plist")))
    }

    @Test
    fun `wraps long data the way plutil does at each depth`() {
        val top = ByteArray(120) { 'A'.code.toByte() }
        val deep = ByteArray(60)
        val dict =
            PlistValue.Dict(
                mapOf(
                    "top" to PlistValue.Data(top),
                    "n" to PlistValue.Dict(mapOf("deep" to PlistValue.Data(deep))),
                ),
            )
        val lines = Plist.write(dict).lines()
        // From `plutil -insert ... -data` on the Mac: 68 characters at depth 1, 60 at depth 2.
        assertEquals("\t\t" + "A".repeat(60), lines[lines.indexOf("\t\t<data>") + 1])
        assertEquals("\t\t" + "A".repeat(20), lines[lines.indexOf("\t\t<data>") + 2])
        assertEquals("\t" + "QUFB".repeat(17), lines[lines.indexOf("\t<data>") + 1])
    }

    @Test
    fun `refuses a binary plist and says how to convert it`() {
        val e = assertFailsWith<IllegalArgumentException> { Plist.parse("bplist00...", "Info.plist") }
        assertTrue("plutil -convert xml1" in e.message!!)
    }

    @Test
    fun `reads nothing from outside the file`() {
        val xxe =
            """
            <?xml version="1.0"?>
            <!DOCTYPE plist [<!ENTITY x SYSTEM "file:///etc/passwd">]>
            <plist version="1.0"><dict><key>k</key><string>&x;</string></dict></plist>
            """.trimIndent()
        val value = runCatching { Plist.parse(xxe, "evil.plist").entries["k"] }.getOrNull()
        assertTrue(value == null || value == PlistValue.Str(""), "read: $value")
    }

    @Test
    fun `merge sets what's asked for, removes what's no longer asked for, keeps the rest`() {
        val existing =
            PlistValue.Dict(
                mapOf(
                    "CFBundleName" to PlistValue.Str("App"),
                    "NSCameraUsageDescription" to PlistValue.Str("old camera text"),
                    // Known (a module names it) but turned off.
                    "NSMicrophoneUsageDescription" to PlistValue.Str("no longer used"),
                    // Written by the plugin before, now out of the block.
                    "UIBackgroundModes" to PlistValue.Arr(listOf(PlistValue.Str("audio"))),
                    // The app's own: neither known nor written by the plugin.
                    "MyOwnKey" to PlistValue.Str("the app's own"),
                ),
            )
        val plan =
            Plan(
                androidPermissions = emptyList(),
                iosTexts = mapOf("NSCameraUsageDescription" to "new camera text"),
                knownIosKeys = setOf("NSCameraUsageDescription", "NSMicrophoneUsageDescription", "NSFaceIDUsageDescription"),
            )
        val merge =
            mergeInfoPlist(
                existing,
                plan,
                extra = mapOf("UIRequiresFullScreen" to PlistValue.Bool(true)),
                tracked = setOf("NSCameraUsageDescription", "UIBackgroundModes"),
            )
        assertEquals(
            mapOf(
                "CFBundleName" to PlistValue.Str("App"),
                "NSCameraUsageDescription" to PlistValue.Str("new camera text"),
                "MyOwnKey" to PlistValue.Str("the app's own"),
                "UIRequiresFullScreen" to PlistValue.Bool(true),
            ),
            merge.plist.entries,
        )
        assertEquals(setOf("NSCameraUsageDescription", "UIRequiresFullScreen"), merge.written)
    }

    private fun modes(vararg m: String) = PlistValue.Arr(m.map { PlistValue.Str(it) })

    private val pushPlan =
        Plan(
            androidPermissions = emptyList(),
            iosTexts = emptyMap(),
            knownIosKeys = emptySet(),
            iosEntitlements = mapOf("aps-environment" to PlistValue.Str("development")),
            knownEntitlements = setOf("aps-environment"),
            iosBackgroundModes = setOf("remote-notification"),
            knownBackgroundModes = setOf("remote-notification"),
        )

    @Test
    fun `background modes are added beside the app's own, and tracked one by one`() {
        val existing = PlistValue.Dict(mapOf("UIBackgroundModes" to modes("audio")))
        val merge = mergeInfoPlist(existing, pushPlan, emptyMap(), emptySet())
        assertEquals(modes("audio", "remote-notification"), merge.plist.entries["UIBackgroundModes"])
        assertEquals(setOf("UIBackgroundModes/remote-notification"), merge.written)
    }

    @Test
    fun `a background mode no longer asked for is removed, and the key with it when empty`() {
        val off = pushPlan.copy(iosBackgroundModes = emptySet())
        val withAudio = PlistValue.Dict(mapOf("UIBackgroundModes" to modes("audio", "remote-notification")))
        assertEquals(modes("audio"), mergeInfoPlist(withAudio, off, emptyMap(), emptySet()).plist.entries["UIBackgroundModes"])

        val alone = PlistValue.Dict(mapOf("UIBackgroundModes" to modes("remote-notification")))
        val merge = mergeInfoPlist(alone, off, emptyMap(), setOf("UIBackgroundModes/remote-notification"))
        assertFalse("UIBackgroundModes" in merge.plist.entries)
        assertEquals(emptySet(), merge.written)
    }

    @Test
    fun `a tracked background mode no module names any more is removed too`() {
        val existing = PlistValue.Dict(mapOf("UIBackgroundModes" to modes("fetch", "location")))
        val plan = pushPlan.copy(iosBackgroundModes = emptySet())
        val merge = mergeInfoPlist(existing, plan, emptyMap(), setOf("UIBackgroundModes/fetch"))
        assertEquals(modes("location"), merge.plist.entries["UIBackgroundModes"])
    }

    @Test
    fun `the app's own UIBackgroundModes owns the list`() {
        val existing = PlistValue.Dict(mapOf("UIBackgroundModes" to modes("audio")))
        val merge = mergeInfoPlist(existing, pushPlan, mapOf("UIBackgroundModes" to modes("fetch")), emptySet())
        assertEquals(modes("fetch"), merge.plist.entries["UIBackgroundModes"])
        assertEquals(setOf("UIBackgroundModes"), merge.written)
    }

    @Test
    fun `entitlements are set, removed when off, and the app's own kept`() {
        val existing =
            PlistValue.Dict(
                mapOf(
                    "com.apple.developer.associated-domains" to modes("applinks:example.com"),
                    "com.apple.security.application-groups" to modes("group.old"),
                ),
            )
        val on = mergeEntitlements(existing, pushPlan, tracked = setOf("entitlements/com.apple.security.application-groups"))
        assertEquals(
            mapOf(
                "aps-environment" to PlistValue.Str("development"),
                "com.apple.developer.associated-domains" to modes("applinks:example.com"),
            ),
            on.plist.entries,
        )
        assertEquals(setOf("entitlements/aps-environment"), on.written)

        val off = mergeEntitlements(on.plist, pushPlan.copy(iosEntitlements = emptyMap()), on.written)
        assertEquals(setOf("com.apple.developer.associated-domains"), off.plist.entries.keys)
        assertEquals(emptySet(), off.written)
    }

    @Test
    fun `the key list round-trips and ignores comments and blank lines`() {
        val text = KeysFile.write(setOf("B", "A"))
        assertTrue(text.startsWith("# "))
        assertTrue(text.endsWith("A\nB\n"))
        assertEquals(setOf("A", "B"), KeysFile.parse(text + "\n  \n# note\n"))
    }
}

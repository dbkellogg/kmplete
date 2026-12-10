package io.github.dbkellogg.kmplete.gradle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ManifestTest {
    private val merged =
        """
        <?xml version="1.0" encoding="utf-8"?>
        <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example">
            <uses-permission android:name="android.permission.CAMERA" />
            <application android:label="x" />
        </manifest>
        """.trimIndent()

    @Test
    fun `adds missing permissions before application, once each`() {
        val out =
            Manifest.addPermissions(
                merged,
                listOf(
                    AndroidPermission("android.permission.CAMERA"),
                    AndroidPermission("android.permission.READ_EXTERNAL_STORAGE", maxSdk = 32),
                ),
            )
        assertEquals(1, Regex("android.permission.CAMERA").findAll(out).count())
        val storage = out.indexOf("android:name=\"android.permission.READ_EXTERNAL_STORAGE\"")
        assertTrue(storage in 0 until out.indexOf("<application"), out)
        assertTrue("android:maxSdkVersion=\"32\"" in out, out)
    }
}

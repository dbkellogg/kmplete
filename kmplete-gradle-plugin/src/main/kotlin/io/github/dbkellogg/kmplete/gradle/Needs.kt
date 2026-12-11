package io.github.dbkellogg.kmplete.gradle

import groovy.json.JsonSlurper
import java.io.File
import java.io.Serializable

/**
 * What one Kmplete module needs from the app, read from the `kmplete-needs.json`
 * the module publishes (see [NeedsVariant]).
 *
 * A module offers *features*. The app turns a feature on in the `kmplete { }` block;
 * the plugin then writes that feature's Android permissions and Info.plist text.
 * A [Feature.required] feature must be turned on whenever the module is used.
 */
internal data class ModuleNeeds(
    val module: String,
    val features: List<Feature>,
)

internal data class Feature(
    val id: String,
    /** How to turn it on in the `kmplete { }` block, for error messages. */
    val dsl: String,
    val required: Boolean = false,
    /** Other features this one needs on as well. */
    val requires: List<String> = emptyList(),
    val androidPermissions: List<AndroidPermission> = emptyList(),
    /** The Info.plist key that holds the text the user sees, if iOS asks for one. */
    val iosUsageKey: String? = null,
    /** Entries for the app's `.entitlements` file, such as `aps-environment`. */
    val iosEntitlements: Map<String, PlistValue> = emptyMap(),
    /** Entries for Info.plist's `UIBackgroundModes`, such as `remote-notification`. */
    val iosBackgroundModes: List<String> = emptyList(),
)

/** A `<uses-permission>`, with `android:maxSdkVersion` when it only applies up to a level. */
public data class AndroidPermission(
    val name: String,
    val maxSdk: Int? = null,
) : Serializable

internal object NeedsFormat {
    /**
     * The newest needs format this plugin reads. A module with a newer one needs a newer plugin.
     *
     * 2 added `ios.entitlements` and `ios.backgroundModes`; a module that uses them
     * says 2, so an older plugin fails instead of skipping them.
     */
    const val SCHEMA = 2

    fun read(file: File): ModuleNeeds = parse(file.readText(), file.path)

    fun parse(
        json: String,
        source: String,
    ): ModuleNeeds {
        fun fail(message: String): Nothing = throw IllegalArgumentException("$source: $message")

        val root = JsonSlurper().parseText(json) as? Map<*, *> ?: fail("not a JSON object")
        val schema = (root["schema"] as? Number)?.toInt() ?: fail("no \"schema\"")
        if (schema > SCHEMA) {
            fail("needs format $schema is newer than this plugin reads ($SCHEMA): update the Kmplete Gradle plugin")
        }
        val module = root["module"] as? String ?: fail("no \"module\"")
        val features =
            (root["features"] as? Map<*, *> ?: emptyMap<Any, Any>()).map { (id, value) ->
                val f = value as? Map<*, *> ?: fail("feature $id is not an object")
                val android = f["android"] as? Map<*, *> ?: emptyMap<Any, Any>()
                val ios = f["ios"] as? Map<*, *> ?: emptyMap<Any, Any>()
                Feature(
                    id = id as String,
                    dsl = f["dsl"] as? String ?: fail("feature $id has no \"dsl\""),
                    required = f["required"] as? Boolean ?: false,
                    requires = (f["requires"] as? List<*>)?.map { it as String } ?: emptyList(),
                    androidPermissions =
                        (android["permissions"] as? List<*>)?.map { p ->
                            when (p) {
                                is String -> AndroidPermission(p)
                                is Map<*, *> -> AndroidPermission(p["name"] as String, (p["maxSdk"] as? Number)?.toInt())
                                else -> fail("feature $id: a permission is neither a name nor an object")
                            }
                        } ?: emptyList(),
                    iosUsageKey = ios["usageKey"] as? String,
                    iosEntitlements =
                        (ios["entitlements"] as? Map<*, *> ?: emptyMap<Any, Any>())
                            .map { (k, v) -> k as String to (entitlementValue(v) ?: fail("feature $id: entitlement $k is not a string, boolean or list of strings")) }
                            .toMap(),
                    iosBackgroundModes = (ios["backgroundModes"] as? List<*>)?.map { it as String } ?: emptyList(),
                )
            }
        return ModuleNeeds(module, features)
    }

    private fun entitlementValue(v: Any?): PlistValue? =
        when (v) {
            is String -> PlistValue.Str(v)
            is Boolean -> PlistValue.Bool(v)
            is List<*> -> if (v.all { it is String }) PlistValue.Arr(v.map { PlistValue.Str(it as String) }) else null
            else -> null
        }
}

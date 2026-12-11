package io.github.dbkellogg.kmplete.gradle

import org.gradle.api.Action
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import javax.inject.Inject

/**
 * The `kmplete { }` block: what the app uses, declared once for Android and iOS.
 *
 * ```
 * kmplete {
 *     permissions {
 *         camera("Scan documents with the camera.")
 *         location(whenInUse = "Show places near you.", always = "Record your route while the app is closed.")
 *         notifications()
 *     }
 *     biometrics("Sign in with Face ID.")
 *     push(silent = true)
 *     ios {
 *         infoPlist = file("../iosApp/Info.plist")
 *         entitlements = file("../iosApp/App.entitlements")
 *     }
 * }
 * ```
 */
public abstract class KmpleteExtension
    @Inject
    constructor(
        objects: ObjectFactory,
    ) {
        /**
         * Feature id to the text iOS shows for it ("" when iOS shows none). The typed
         * functions below fill this; [feature] reaches any feature a module offers.
         */
        public abstract val features: MapProperty<String, String>

        public val permissions: Permissions = objects.newInstance(Permissions::class.java, features)
        public val android: AndroidConfig = objects.newInstance(AndroidConfig::class.java)
        public val ios: IosConfig = objects.newInstance(IosConfig::class.java)

        public fun permissions(action: Action<Permissions>): Unit = action.execute(permissions)

        public fun android(action: Action<AndroidConfig>): Unit = action.execute(android)

        public fun ios(action: Action<IosConfig>): Unit = action.execute(ios)

        /** kmplete-biometrics: the reason iOS shows the first time the app uses Face ID. */
        public fun biometrics(faceIdReason: String) {
            features.put("faceId", faceIdReason)
        }

        /**
         * kmplete-push: push notifications. iOS gets the `aps-environment`
         * entitlement. With [silent], a push with no alert also wakes the app in the
         * background (iOS: the `remote-notification` background mode).
         */
        @JvmOverloads
        public fun push(silent: Boolean = false) {
            features.put("push", "")
            if (silent) features.put("silentPush", "")
        }

        /** Turns on any feature a Kmplete module offers, by its id. */
        @JvmOverloads
        public fun feature(
            id: String,
            iosText: String = "",
        ) {
            features.put(id, iosText)
        }

        /** kmplete-permissions. Each text is what iOS shows when it asks the user. */
        public abstract class Permissions
            @Inject
            constructor(
                private val features: MapProperty<String, String>,
            ) {
                public fun camera(iosText: String) {
                    features.put("camera", iosText)
                }

                public fun microphone(iosText: String) {
                    features.put("microphone", iosText)
                }

                /** Location while the app is in use and, with [always], in the background too. */
                @JvmOverloads
                public fun location(
                    whenInUse: String,
                    always: String? = null,
                ) {
                    features.put("location", whenInUse)
                    if (always != null) features.put("locationAlways", always)
                }

                /** Showing notifications. iOS asks without a text of the app's. */
                public fun notifications() {
                    features.put("notifications", "")
                }

                /** The whole photo library. The system photo picker needs no permission. */
                public fun photos(iosText: String) {
                    features.put("photos", iosText)
                }
            }

        public abstract class AndroidConfig {
            /** Permissions of the app's own, beyond what Kmplete modules need. */
            public abstract val permissions: ListProperty<AndroidPermission>

            @JvmOverloads
            public fun permission(
                name: String,
                maxSdk: Int? = null,
            ) {
                permissions.add(AndroidPermission(name, maxSdk))
            }
        }

        public abstract class IosConfig {
            /**
             * The app's checked-in Info.plist. `kmpleteSyncIos` writes into it and
             * `kmpleteCheckIos` (part of `check`) fails when it's out of date. Unset,
             * the plugin leaves iOS alone.
             */
            public abstract val infoPlist: RegularFileProperty

            /**
             * The app's checked-in `.entitlements` file, the one `CODE_SIGN_ENTITLEMENTS`
             * names in the Xcode project. Needed once a module needs an entitlement;
             * `kmpleteSyncIos` creates it if it doesn't exist.
             */
            public abstract val entitlements: RegularFileProperty

            /**
             * The list of keys the plugin wrote into Info.plist, so it can remove one
             * when it leaves this block. Checked in. Defaults to
             * `kmplete-info-plist-keys.txt` beside this build file; keep it out of the
             * Xcode project folder, or Xcode copies it into the app.
             */
            public abstract val keysFile: RegularFileProperty

            /** Info.plist keys of the app's own. Removed from Info.plist when removed here. */
            public abstract val plistValues: MapProperty<String, PlistValue>

            public fun plist(
                key: String,
                value: String,
            ) {
                plistValues.put(key, PlistValue.Str(value))
            }

            public fun plist(
                key: String,
                value: Boolean,
            ) {
                plistValues.put(key, PlistValue.Bool(value))
            }

            public fun plist(
                key: String,
                value: Int,
            ) {
                plistValues.put(key, PlistValue.Integer(value.toLong()))
            }

            public fun plist(
                key: String,
                value: List<String>,
            ) {
                plistValues.put(key, PlistValue.Arr(value.map { PlistValue.Str(it) }))
            }
        }
    }

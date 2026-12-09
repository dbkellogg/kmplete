package io.github.dbkellogg.kmplete.permissions

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeAudio
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreLocation.CLAccuracyAuthorization
import platform.CoreLocation.CLLocationManager
import platform.Foundation.NSBundle
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Photos.PHAccessLevelReadWrite
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.coroutines.resume

internal actual fun platformPermissions(): Permissions = IosPermissions()

internal class IosPermissions : Permissions {
    private val defaults = NSUserDefaults.standardUserDefaults

    override suspend fun status(permission: Permission): PermissionStatus {
        notDeclared(permission)?.let { return it }
        return current(permission)
    }

    override suspend fun request(permission: Permission): PermissionStatus {
        notDeclared(permission)?.let { return it }
        if (current(permission) != PermissionStatus.NotDetermined) return current(permission)
        when (permission) {
            Permission.Camera -> suspendCancellableCoroutine { c -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { c.resume(Unit) } }
            Permission.Microphone -> suspendCancellableCoroutine { c -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeAudio) { c.resume(Unit) } }
            Permission.Location -> requestLocation(always = false)
            Permission.LocationAlways -> {
                if (current(Permission.Location) == PermissionStatus.NotDetermined) requestLocation(always = false)
                if (current(Permission.Location) is PermissionStatus.Granted) {
                    defaults.setBool(true, ASKED_ALWAYS)
                    requestLocation(always = true)
                }
            }
            Permission.Notifications ->
                suspendCancellableCoroutine { c ->
                    UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
                        UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge,
                    ) { _, _ -> c.resume(Unit) }
                }
            Permission.Photos -> suspendCancellableCoroutine { c -> PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelReadWrite) { c.resume(Unit) } }
        }
        return current(permission)
    }

    override fun openSettings() {
        val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any?>(), null)
    }

    private fun notDeclared(permission: Permission): PermissionStatus.NotDeclared? {
        val key = usageKey(permission) ?: return null
        if (NSBundle.mainBundle.objectForInfoDictionaryKey(key) != null) return null
        return PermissionStatus.NotDeclared(key, "Info.plist has no $key; iOS ends the app if it asks without one.")
    }

    @OptIn(ExperimentalForeignApi::class)
    private suspend fun current(permission: Permission): PermissionStatus {
        val auth =
            when (permission) {
                Permission.Camera -> avAuth(AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo))
                Permission.Microphone -> avAuth(AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeAudio))
                Permission.Location, Permission.LocationAlways -> clAuth(locationManager().authorizationStatus)
                Permission.Notifications ->
                    unAuth(
                        suspendCancellableCoroutine { c ->
                            UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { c.resume(it!!.authorizationStatus) }
                        },
                    )
                Permission.Photos -> phAuth(PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite))
            }
        val reduced =
            permission in setOf(Permission.Location, Permission.LocationAlways) &&
                locationManager().accuracyAuthorization == CLAccuracyAuthorization.CLAccuracyAuthorizationReducedAccuracy
        return statusFor(permission, auth, reduced, defaults.boolForKey(ASKED_ALWAYS))
    }

    private suspend fun locationManager(): CLLocationManager = withContext(Dispatchers.Main) { CLLocationManager() }

    private suspend fun requestLocation(always: Boolean) = withContext(Dispatchers.Main) { LocationAsk(always).run() }

    private companion object {
        const val ASKED_ALWAYS = "kmplete.permissions.askedLocationAlways"
    }
}

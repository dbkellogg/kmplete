package io.github.dbkellogg.kmplete.permissions

/**
 * The Info.plist entry each permission needs; iOS ends the app if it asks without one.
 * Notifications need none.
 */
internal fun usageKey(permission: Permission): String? =
    when (permission) {
        Permission.Camera -> "NSCameraUsageDescription"
        Permission.Microphone -> "NSMicrophoneUsageDescription"
        Permission.Location -> "NSLocationWhenInUseUsageDescription"
        Permission.LocationAlways -> "NSLocationAlwaysAndWhenInUseUsageDescription"
        Permission.Notifications -> null
        Permission.Photos -> "NSPhotoLibraryUsageDescription"
    }

/**
 * The statuses iOS frameworks share, under different names
 * (AVAuthorizationStatus, CLAuthorizationStatus, PHAuthorizationStatus,
 * UNAuthorizationStatus). iOS never shows a permission's dialog twice, so a "no"
 * is always [PermissionStatus.Blocked]; [PermissionStatus.Denied] never happens on iOS.
 */
internal enum class IosAuth { NotDetermined, Restricted, Denied, Granted, Limited, WhenInUse, Always }

internal fun statusFor(permission: Permission, auth: IosAuth, reducedAccuracy: Boolean, askedForAlways: Boolean): PermissionStatus {
    val approximate = if (reducedAccuracy) Partial.ApproximateLocation else null
    return when (auth) {
        IosAuth.NotDetermined -> PermissionStatus.NotDetermined
        IosAuth.Restricted -> PermissionStatus.Restricted
        IosAuth.Denied -> PermissionStatus.Blocked
        IosAuth.Granted -> PermissionStatus.Granted()
        IosAuth.Limited -> PermissionStatus.Granted(Partial.SelectedPhotos)
        IosAuth.Always -> PermissionStatus.Granted(approximate)
        IosAuth.WhenInUse ->
            when {
                permission != Permission.LocationAlways -> PermissionStatus.Granted(approximate)
                // iOS offers the upgrade to "Always" once; after that only Settings can change it.
                askedForAlways -> PermissionStatus.Blocked
                else -> PermissionStatus.NotDetermined
            }
    }
}

// Raw values, from the iOS SDK headers.
internal fun avAuth(raw: Long): IosAuth =
    when (raw) {
        0L -> IosAuth.NotDetermined
        1L -> IosAuth.Restricted
        2L -> IosAuth.Denied
        else -> IosAuth.Granted
    }

internal fun clAuth(raw: Int): IosAuth =
    when (raw) {
        0 -> IosAuth.NotDetermined
        1 -> IosAuth.Restricted
        2 -> IosAuth.Denied
        3 -> IosAuth.Always
        else -> IosAuth.WhenInUse
    }

internal fun phAuth(raw: Long): IosAuth =
    when (raw) {
        0L -> IosAuth.NotDetermined
        1L -> IosAuth.Restricted
        2L -> IosAuth.Denied
        4L -> IosAuth.Limited
        else -> IosAuth.Granted
    }

/** Provisional (quiet) and ephemeral (App Clip) notifications count as granted. */
internal fun unAuth(raw: Long): IosAuth =
    when (raw) {
        0L -> IosAuth.NotDetermined
        1L -> IosAuth.Denied
        else -> IosAuth.Granted
    }

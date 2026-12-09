package io.github.dbkellogg.kmplete.permissions

/**
 * Runtime permissions, with the same answers on Android and iOS.
 *
 * Every permission also needs an entry in AndroidManifest.xml and, for most,
 * Info.plist. Without it, Android silently denies the request and iOS ends the
 * app; Kmplete returns [PermissionStatus.NotDeclared] instead, naming the entry.
 */
public interface Permissions {
    /** Where [permission] stands, without asking the user. */
    public suspend fun status(permission: Permission): PermissionStatus

    /**
     * Asks the user for [permission] if the platform still allows asking, and
     * returns where it stands afterwards.
     *
     * - Already granted in full, or blocked: returns at once (only Settings can
     *   change a block; see [openSettings]).
     * - Granted in part ([PermissionStatus.Granted.partial]): Android asks for the
     *   rest (precise location, more photos); iOS only offers that in Settings.
     * - [Permission.LocationAlways]: asks for [Permission.Location] first if needed;
     *   Android 11+ then opens Settings, as the system requires.
     */
    public suspend fun request(permission: Permission): PermissionStatus

    /** Opens this app's page in the system Settings. */
    public fun openSettings()
}

/** The permissions on this device. */
public fun Permissions(): Permissions = platformPermissions()

internal expect fun platformPermissions(): Permissions

public enum class Permission {
    Camera,
    Microphone,

    /** Location while the app is in use. The user may grant only approximate location. */
    Location,

    /**
     * Location in the background too. Kmplete asks for [Location] first if it
     * isn't granted, as both platforms require.
     */
    LocationAlways,

    /** Showing notifications. */
    Notifications,

    /**
     * The whole photo library. Most apps don't need this: the system photo picker
     * works without any permission on both platforms.
     */
    Photos,
}

public sealed interface PermissionStatus {
    /** Never asked: [Permissions.request] will show the system dialog. */
    public data object NotDetermined : PermissionStatus

    /** Granted, perhaps only in part (see [partial]). */
    public data class Granted(val partial: Partial? = null) : PermissionStatus

    /** The user said no, but the app may ask again. Explain why first. */
    public data object Denied : PermissionStatus

    /** The system won't show the dialog again: only Settings can change it. */
    public data object Blocked : PermissionStatus

    /** iOS: parental controls or device management forbid it. The user can't change it. */
    public data object Restricted : PermissionStatus

    /** The app's manifest or Info.plist lacks [entry]. A mistake in the app, not something the user can fix. */
    public data class NotDeclared(val entry: String, val message: String) : PermissionStatus
}

/** How a grant falls short of the whole thing. */
public enum class Partial {
    /** Location is approximate, not precise. */
    ApproximateLocation,

    /** Only photos the user picked, not the whole library. */
    SelectedPhotos,
}

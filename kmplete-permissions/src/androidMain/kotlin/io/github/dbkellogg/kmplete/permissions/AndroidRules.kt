package io.github.dbkellogg.kmplete.permissions

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.CAMERA
import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.Manifest.permission.RECORD_AUDIO

/**
 * What one [Permission] means on Android at API level [sdk]: the manifest
 * permissions it needs ([required]), the extra ones asked for when declared
 * ([optional]), and how a set of grants reads.
 *
 * Pure, so it can be tested on the JVM.
 */
internal class AndroidRule(
    val required: List<String>,
    val optional: List<String> = emptyList(),
    /** Granted, and how fully, given what the system says is granted; null if not granted. */
    val grant: (isGranted: (String) -> Boolean) -> PermissionStatus.Granted?,
)

internal fun ruleFor(permission: Permission, sdk: Int): AndroidRule? =
    when (permission) {
        Permission.Camera -> single(CAMERA)
        Permission.Microphone -> single(RECORD_AUDIO)
        Permission.Location -> locationRule
        Permission.LocationAlways -> if (sdk >= 29) backgroundLocationRule else locationRule
        // Before Android 13 there's no runtime permission: only the Settings switch.
        Permission.Notifications -> if (sdk >= 33) single(POST_NOTIFICATIONS) else null
        Permission.Photos ->
            when {
                sdk >= 34 ->
                    AndroidRule(listOf(READ_MEDIA_IMAGES), optional = listOf(READ_MEDIA_VISUAL_USER_SELECTED)) { granted ->
                        when {
                            granted(READ_MEDIA_IMAGES) -> PermissionStatus.Granted()
                            granted(READ_MEDIA_VISUAL_USER_SELECTED) -> PermissionStatus.Granted(Partial.SelectedPhotos)
                            else -> null
                        }
                    }
                sdk >= 33 -> single(READ_MEDIA_IMAGES)
                else -> single(READ_EXTERNAL_STORAGE)
            }
    }

private fun single(permission: String) =
    AndroidRule(listOf(permission)) { granted -> if (granted(permission)) PermissionStatus.Granted() else null }

/** Background on top of foreground; as precise as the foreground grant. */
private val backgroundLocationRule =
    AndroidRule(listOf(ACCESS_BACKGROUND_LOCATION)) { granted ->
        if (granted(ACCESS_BACKGROUND_LOCATION)) locationRule.grant(granted) else null
    }

/** Coarse is the minimum; fine is asked for too when the app declares it. */
private val locationRule =
    AndroidRule(listOf(ACCESS_COARSE_LOCATION), optional = listOf(ACCESS_FINE_LOCATION)) { granted ->
        when {
            granted(ACCESS_FINE_LOCATION) -> PermissionStatus.Granted()
            granted(ACCESS_COARSE_LOCATION) -> PermissionStatus.Granted(Partial.ApproximateLocation)
            else -> null
        }
    }

/** Where a permission stands without asking, given whether Kmplete has asked before. */
internal fun statusWithoutAsking(granted: PermissionStatus.Granted?, askedBefore: Boolean, rationale: Boolean): PermissionStatus =
    when {
        granted != null -> granted
        !askedBefore -> PermissionStatus.NotDetermined
        rationale -> PermissionStatus.Denied
        else -> PermissionStatus.Blocked
    }

/** How a request ended, and whether to remember that the app has asked. */
internal data class Answer(val status: PermissionStatus, val rememberAsked: Boolean)

/**
 * Reads the answer to a request.
 *
 * Android says only "granted or not" and, through the rationale flag, "you may
 * ask again". Comparing that flag before and after the request tells the cases apart:
 * - **Rationale now**: the user said no and may be asked again.
 * - **Answered almost at once**: the system refused without a dialog, because it
 *   was already blocked (for example, Kmplete forgot it had asked when the app's
 *   data was cleared, but the system didn't).
 * - **Rationale before, not now**: a second "no" (or "Don't ask again" before
 *   Android 11). The system won't ask again.
 * - **No rationale either side**: the user dismissed the first dialog without
 *   answering. That doesn't count as asking.
 */
internal fun answer(granted: PermissionStatus.Granted?, rationaleBefore: Boolean, rationaleAfter: Boolean, answeredInMillis: Long): Answer =
    when {
        granted != null -> Answer(granted, rememberAsked = true)
        rationaleAfter -> Answer(PermissionStatus.Denied, rememberAsked = true)
        answeredInMillis < NO_DIALOG_MILLIS -> Answer(PermissionStatus.Blocked, rememberAsked = true)
        rationaleBefore -> Answer(PermissionStatus.Blocked, rememberAsked = true)
        else -> Answer(PermissionStatus.Denied, rememberAsked = false)
    }

/** Faster than anyone can read and answer a dialog. */
internal const val NO_DIALOG_MILLIS = 300L

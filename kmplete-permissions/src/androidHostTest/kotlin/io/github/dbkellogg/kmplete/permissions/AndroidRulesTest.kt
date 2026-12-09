package io.github.dbkellogg.kmplete.permissions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AndroidRulesTest {
    private val fine = "android.permission.ACCESS_FINE_LOCATION"
    private val coarse = "android.permission.ACCESS_COARSE_LOCATION"

    @Test
    fun locationIsApproximateWithCoarseOnly() {
        val rule = ruleFor(Permission.Location, 35)!!
        assertEquals(PermissionStatus.Granted(Partial.ApproximateLocation), rule.grant { it == coarse })
        assertEquals(PermissionStatus.Granted(), rule.grant { it == fine || it == coarse })
        assertNull(rule.grant { false })
    }

    @Test
    fun backgroundLocationIsAsPreciseAsTheForegroundGrant() {
        val rule = ruleFor(Permission.LocationAlways, 35)!!
        val background = "android.permission.ACCESS_BACKGROUND_LOCATION"
        assertEquals(PermissionStatus.Granted(Partial.ApproximateLocation), rule.grant { it == background || it == coarse })
        assertEquals(PermissionStatus.Granted(), rule.grant { it == background || it == coarse || it == fine })
        assertNull(rule.grant { it == coarse || it == fine })
    }

    @Test
    fun notificationsHaveNoRuntimePermissionBeforeAndroid13() {
        assertNull(ruleFor(Permission.Notifications, 32))
        assertEquals(listOf("android.permission.POST_NOTIFICATIONS"), ruleFor(Permission.Notifications, 33)!!.required)
    }

    @Test
    fun backgroundLocationIsItsOwnPermissionFromAndroid10() {
        assertEquals(listOf(coarse), ruleFor(Permission.LocationAlways, 28)!!.required)
        assertEquals(listOf("android.permission.ACCESS_BACKGROUND_LOCATION"), ruleFor(Permission.LocationAlways, 29)!!.required)
    }

    @Test
    fun photosPickedByTheUserArePartial() {
        val rule = ruleFor(Permission.Photos, 34)!!
        assertEquals(PermissionStatus.Granted(Partial.SelectedPhotos), rule.grant { it == "android.permission.READ_MEDIA_VISUAL_USER_SELECTED" })
        assertEquals(listOf("android.permission.READ_EXTERNAL_STORAGE"), ruleFor(Permission.Photos, 32)!!.required)
    }

    @Test
    fun statusBeforeAskingTellsNeverAskedFromBlocked() {
        assertEquals(PermissionStatus.NotDetermined, statusWithoutAsking(null, askedBefore = false, rationale = false))
        assertEquals(PermissionStatus.Denied, statusWithoutAsking(null, askedBefore = true, rationale = true))
        assertEquals(PermissionStatus.Blocked, statusWithoutAsking(null, askedBefore = true, rationale = false))
        assertEquals(PermissionStatus.Granted(), statusWithoutAsking(PermissionStatus.Granted(), askedBefore = false, rationale = false))
    }

    @Test
    fun anInstantRefusalMeansBlocked() {
        // E.g. after the app's data was cleared: Kmplete forgot it had asked, the system didn't.
        assertEquals(Answer(PermissionStatus.Blocked, true), answer(null, rationaleBefore = false, rationaleAfter = false, answeredInMillis = 40))
    }

    @Test
    fun aFirstNoIsDenied() {
        assertEquals(Answer(PermissionStatus.Denied, true), answer(null, rationaleBefore = false, rationaleAfter = true, answeredInMillis = 3000))
    }

    @Test
    fun aSecondNoIsBlocked() {
        assertEquals(Answer(PermissionStatus.Blocked, true), answer(null, rationaleBefore = true, rationaleAfter = false, answeredInMillis = 3000))
    }

    @Test
    fun aDismissedFirstDialogDoesNotCountAsAsking() {
        assertEquals(Answer(PermissionStatus.Denied, false), answer(null, rationaleBefore = false, rationaleAfter = false, answeredInMillis = 3000))
    }

    @Test
    fun aDismissedSecondDialogIsStillDenied() {
        assertEquals(Answer(PermissionStatus.Denied, true), answer(null, rationaleBefore = true, rationaleAfter = true, answeredInMillis = 3000))
    }
}

package io.github.dbkellogg.kmplete.permissions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IosRulesTest {
    @Test
    fun aNoIsAlwaysBlockedOnIos() {
        Permission.entries.forEach { assertEquals(PermissionStatus.Blocked, statusFor(it, IosAuth.Denied, false, false)) }
    }

    @Test
    fun whileUsingIsGrantedForLocationButNotForAlways() {
        assertEquals(PermissionStatus.Granted(), statusFor(Permission.Location, IosAuth.WhenInUse, false, false))
        assertEquals(PermissionStatus.NotDetermined, statusFor(Permission.LocationAlways, IosAuth.WhenInUse, false, askedForAlways = false))
        assertEquals(PermissionStatus.Blocked, statusFor(Permission.LocationAlways, IosAuth.WhenInUse, false, askedForAlways = true))
    }

    @Test
    fun reducedAccuracyIsApproximate() {
        assertEquals(PermissionStatus.Granted(Partial.ApproximateLocation), statusFor(Permission.Location, IosAuth.WhenInUse, true, false))
        assertEquals(PermissionStatus.Granted(Partial.ApproximateLocation), statusFor(Permission.LocationAlways, IosAuth.Always, true, true))
    }

    @Test
    fun limitedPhotosArePartial() {
        assertEquals(PermissionStatus.Granted(Partial.SelectedPhotos), statusFor(Permission.Photos, phAuth(4), false, false))
    }

    @Test
    fun rawValuesMatchTheSdk() {
        assertEquals(IosAuth.Restricted, avAuth(1))
        assertEquals(IosAuth.Always, clAuth(3))
        assertEquals(IosAuth.WhenInUse, clAuth(4))
        assertEquals(IosAuth.Granted, unAuth(3)) // provisional
        assertEquals(IosAuth.Denied, unAuth(1))
    }

    @Test
    fun notificationsNeedNoInfoPlistEntry() {
        assertNull(usageKey(Permission.Notifications))
    }
}

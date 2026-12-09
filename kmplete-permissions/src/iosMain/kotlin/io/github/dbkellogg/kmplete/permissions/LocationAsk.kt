package io.github.dbkellogg.kmplete.permissions

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.darwin.NSObject
import kotlin.coroutines.resume

/**
 * One request for location access, waiting for the answer. Main thread only.
 *
 * CoreLocation only reports a change, and "Keep Only While Using" changes
 * nothing, so this finishes on whichever comes first:
 * - CoreLocation reports a new status;
 * - the app becomes active again after the alert covered it;
 * - no alert appeared within [NO_ALERT_MILLIS] (iOS declined to show one).
 *
 * It starts only once the app is active: right after an earlier alert (asking
 * for "While Using" before "Always") the app is still inactive, and a second
 * alert then wouldn't be noticed.
 */
internal class LocationAsk(private val always: Boolean) {
    // Held here because CLLocationManager holds its delegate weakly.
    private val manager = CLLocationManager()
    private val before = manager.authorizationStatus
    private var alertShown = false
    private var waiting: CancellableContinuation<Unit>? = null

    private val delegate =
        object : NSObject(), CLLocationManagerDelegateProtocol {
            override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
                // Also called once at the start with the current status: only a change is an answer.
                if (manager.authorizationStatus != before) finish()
            }
        }

    suspend fun run() {
        val center = NSNotificationCenter.defaultCenter
        untilActive(center)
        val observers =
            listOf(
                center.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) { alertShown = true },
                center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { if (alertShown) finish() },
            )
        try {
            coroutineScope {
                launch {
                    delay(NO_ALERT_MILLIS)
                    if (!alertShown) finish()
                }
                suspendCancellableCoroutine { continuation ->
                    waiting = continuation
                    manager.delegate = delegate
                    if (always) manager.requestAlwaysAuthorization() else manager.requestWhenInUseAuthorization()
                }
                coroutineContext.cancelChildren()
            }
        } finally {
            observers.forEach(center::removeObserver)
            manager.delegate = null
            waiting = null
        }
    }

    private suspend fun untilActive(center: NSNotificationCenter) {
        if (UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive) return
        var observer: Any? = null
        try {
            withTimeoutOrNull(ACTIVE_TIMEOUT_MILLIS) {
                suspendCancellableCoroutine { continuation ->
                    observer =
                        center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
                            if (continuation.isActive) continuation.resume(Unit)
                        }
                }
            }
        } finally {
            observer?.let(center::removeObserver)
        }
    }

    private fun finish() {
        waiting?.let {
            waiting = null
            if (it.isActive) it.resume(Unit)
        }
    }

    private companion object {
        const val NO_ALERT_MILLIS = 1_500L
        const val ACTIVE_TIMEOUT_MILLIS = 5_000L
    }
}

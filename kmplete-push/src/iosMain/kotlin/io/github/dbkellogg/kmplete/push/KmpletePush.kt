package io.github.dbkellogg.kmplete.push

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.UIKit.UIApplication
import platform.UIKit.registerForRemoteNotifications
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationDefaultActionIdentifier
import platform.UserNotifications.UNNotificationPresentationOptionBadge
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject
import platform.posix.memcpy

/**
 * What only the iOS app delegate receives, handed to Kmplete. In Swift:
 *
 * ```swift
 * class AppDelegate: NSObject, UIApplicationDelegate {
 *     func application(_ application: UIApplication,
 *                      didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
 *         KmpletePush.shared.start()
 *         return true
 *     }
 *     func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
 *         KmpletePush.shared.didRegister(deviceToken: deviceToken)
 *     }
 *     func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
 *         KmpletePush.shared.didFailToRegister(error: error)
 *     }
 *     func application(_ application: UIApplication, didReceiveRemoteNotification userInfo: [AnyHashable: Any],
 *                      fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void) {
 *         KmpletePush.shared.didReceiveRemoteNotification(userInfo: userInfo) { completionHandler(.newData) }
 *     }
 * }
 * ```
 *
 * A SwiftUI app adds it with `@UIApplicationDelegateAdaptor(AppDelegate.self)`.
 * For Swift to see this object, the app's Kotlin framework exports kmplete-push
 * (`export(...)` in the framework block, with an `api` dependency).
 */
public object KmpletePush {
    private val scope: CoroutineScope = MainScope()
    private var useFirebase = false
    private var registration = CompletableDeferred<TokenResult>()

    // The notification center holds its delegate weakly: this keeps it alive.
    private val centerDelegate by lazy { CenterDelegate() }

    /**
     * Call from `application(_:didFinishLaunchingWithOptions:)`. Makes Kmplete the
     * notification center's delegate, which shows notifications while the app is in
     * front and reports taps, including the one that launched the app.
     *
     * An app with its own `UNUserNotificationCenterDelegate` keeps it: Kmplete only
     * takes the place when it's empty. That delegate then calls [presentationOptions]
     * and [didReceive] from its own methods.
     */
    public fun start() {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        if (center.delegate == null) center.delegate = centerDelegate
    }

    /**
     * For an app that uses Firebase on iOS: [Push.token] then answers with the FCM
     * token the app passes to [firebaseToken], not the APNs token. Kmplete doesn't
     * link Firebase itself; the app adds Firebase's iOS SDK and passes the token
     * from `MessagingDelegate.messaging(_:didReceiveRegistrationToken:)`.
     * Call before asking for the token, in the app delegate's launch.
     */
    public fun useFirebaseTokens() {
        useFirebase = true
    }

    /** The FCM token, from Firebase's `MessagingDelegate`. See [useFirebaseTokens]. */
    public fun firebaseToken(token: String) {
        val pushToken = PushToken(token, PushService.Fcm)
        iosHub.newToken(pushToken)
        if (useFirebase) registration.complete(TokenResult.Token(pushToken))
    }

    /** From `application(_:didRegisterForRemoteNotificationsWithDeviceToken:)`. */
    public fun didRegister(deviceToken: NSData) {
        if (useFirebase) return // Firebase gets the APNs token itself and answers with its own.
        val token = PushToken(IosMessages.hex(deviceToken.toByteArray()), PushService.Apns)
        iosHub.newToken(token)
        registration.complete(TokenResult.Token(token))
    }

    /** From `application(_:didFailToRegisterForRemoteNotificationsWithError:)`. */
    public fun didFailToRegister(error: NSError) {
        registration.complete(IosMessages.registrationFailure(error.localizedDescription))
    }

    /**
     * From `application(_:didReceiveRemoteNotification:fetchCompletionHandler:)`:
     * a silent push, or any push while the app is in front. [completionHandler]
     * runs once the app's handler (see [Push.handleMessages]) is done.
     */
    public fun didReceiveRemoteNotification(
        userInfo: Map<Any?, *>,
        completionHandler: () -> Unit,
    ) {
        scope.launch {
            try {
                iosHub.received(IosMessages.fromUserInfo(userInfo, id = null), sameAs = IosMessages.sameAsKey(userInfo))
            } finally {
                completionHandler()
            }
        }
    }

    /**
     * For an app with its own notification center delegate: call from its
     * `userNotificationCenter(_:willPresent:withCompletionHandler:)` and pass the
     * result to the completion handler.
     */
    public fun presentationOptions(notification: UNNotification): UNNotificationPresentationOptions {
        val userInfo = notification.request.content.userInfo
        // A push that also wakes the app can arrive through didReceiveRemoteNotification
        // too (on a phone; the simulator only calls this): the key passes it on once.
        val message = IosMessages.fromUserInfo(userInfo, notification.request.identifier)
        scope.launch { iosHub.received(message, sameAs = IosMessages.sameAsKey(userInfo)) }
        return if (iosHub.showInForeground) {
            UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList or
                UNNotificationPresentationOptionSound or UNNotificationPresentationOptionBadge
        } else {
            0u
        }
    }

    /**
     * For an app with its own notification center delegate: call from its
     * `userNotificationCenter(_:didReceive:withCompletionHandler:)`.
     */
    public fun didReceive(response: UNNotificationResponse) {
        if (response.actionIdentifier != UNNotificationDefaultActionIdentifier) return
        val request = response.notification.request
        iosHub.tapped(IosMessages.fromUserInfo(request.content.userInfo, request.identifier))
    }

    /** Asks iOS for the token; [Push.token] waits for the answer. On the main thread, as are the delegate calls. */
    internal suspend fun register(): TokenResult {
        val pending =
            withContext(Dispatchers.Main) {
                val wanted = if (useFirebase) PushService.Fcm else PushService.Apns
                iosHub.currentToken?.takeIf { it.service == wanted }?.let { return@withContext null }
                // Answered before, without a token (a token returns above): ask again.
                if (registration.isCompleted) registration = CompletableDeferred()
                UIApplication.sharedApplication.registerForRemoteNotifications()
                registration
            } ?: return TokenResult.Token(iosHub.currentToken!!)
        return IosMessages.awaitRegistration(pending, useFirebase)
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun NSData.toByteArray(): ByteArray {
        val size = length.toInt()
        val out = ByteArray(size)
        if (size > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
        return out
    }

    // A class, not an object: Kotlin/Native can't compile an object that extends NSObject.
    private class CenterDelegate : NSObject(), UNUserNotificationCenterDelegateProtocol {
        @ObjCSignatureOverride
        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            willPresentNotification: UNNotification,
            withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
        ) {
            withCompletionHandler(presentationOptions(willPresentNotification))
        }

        @ObjCSignatureOverride
        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            didReceiveNotificationResponse: UNNotificationResponse,
            withCompletionHandler: () -> Unit,
        ) {
            didReceive(didReceiveNotificationResponse)
            withCompletionHandler()
        }
    }
}

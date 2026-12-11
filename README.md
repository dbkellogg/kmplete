# Kmplete

The missing pieces for Kotlin Multiplatform apps.

> Work in progress. Nothing is published yet.

Kmplete is three things that work together:

1. **Modules**: one Kotlin API for the platform features every app needs, backed by
   the real Android and iOS SDKs.
2. **Gradle plugin**: declare permissions and the like once; the plugin writes the
   AndroidManifest entries, Info.plist keys and iOS entitlements. Each module
   declares what it needs, so a missing entry fails the build instead of the app.
3. **Native controls**: Compose components that use real UIKit controls on iOS
   and Material on Android, behind one API. The first is a text field.

## Modules

| Module | What it does | Status |
|---|---|---|
| `kmplete-storage` | Encrypted key-value storage | Built |
| `kmplete-biometrics` | Face ID, Touch ID, Android biometrics, and biometric-protected secrets | Built |
| `kmplete-permissions` | Ask for and check permissions, with the same answers on both platforms | Built |
| `kmplete-controls` | Native controls for Compose: a text field that is a real UITextField (or UITextView) on iOS | Built |
| `kmplete-push` | Push notifications: FCM on Android, APNs on iOS, one API | Built |

Android 7.0 (API 24) and iOS 16 or later.

### Secure storage

```kotlin
val storage = SecureStorage()            // or SecureStorage("payments") for a separate store

storage.putString("refresh-token", token)
val token: String? = storage.getString("refresh-token")
storage.remove("refresh-token")
```

- **Android**: AES-256-GCM with a key held in the Android Keystore. Key names are
  stored as HMACs, so the file on disk shows neither names nor values.
- **iOS**: Keychain items, readable after the first unlock, never synced to other devices.
- **The same lifetime on both**: values last as long as the app is installed. iOS
  Keychain items normally outlive an uninstall; Kmplete clears them on the first
  launch after a reinstall.
- **Can lose data, and says so**: if the encryption key is lost (a backup restored
  onto a new phone), unreadable values are deleted and read as `null` rather than
  crashing. Keep anything you can't afford to lose on your server.
- `InMemorySecureStorage` is a drop-in for tests and previews.

No setup is needed on Android: Kmplete starts itself through androidx.startup.

### Biometrics

```kotlin
when (val result = Biometrics().authenticate(Prompt(title = "Unlock Notes", reason = "Confirm it's you"))) {
    AuthResult.Success -> unlock()
    AuthResult.Cancelled -> Unit
    is AuthResult.LockedOut -> when (result.until) {
        Lockout.Temporary -> showHint("Try again in a moment")
        Lockout.UntilDeviceUnlock -> askForPassword()
    }
    else -> fallBackToPassword()
}
```

- One result type for both platforms. Lockouts keep their length: Android's
  30-second lockout is `Temporary`; a lockout that needs the device passcode is
  `UntilDeviceUnlock`.
- Optional device-passcode fallback, per call.
- Android needs no setup, and works with a plain `ComponentActivity`.
- On iOS, a missing `NSFaceIDUsageDescription` is reported as
  `Unavailable(MissingUsageDescription)` instead of iOS ending the app.

`authenticate()` is a check, not protection: on a rooted or jailbroken phone its
answer can be faked. For data, use **`BiometricSecrets`**, which only a real scan
can decrypt:

```kotlin
val secrets = BiometricSecrets()
secrets.putString("refresh-token", token)                  // no prompt
when (val read = secrets.get("refresh-token", prompt)) {     // prompt
    is SecretResult.Found -> use(read.string)
    SecretResult.Invalidated -> signInAgain()               // biometrics changed
    SecretResult.NotFound -> signIn()
    is SecretResult.NotAuthenticated -> handle(read.result)
}
```

- **Android**: each value is AES-256-GCM encrypted under a fresh key, wrapped by an
  RSA key pair in the Keystore whose private key needs a strong biometric for
  every use.
- **iOS**: Keychain items whose access control requires biometry.
- By default, enrolling a new fingerprint or face makes existing secrets
  unreadable (`Invalidated`), so someone who knows the passcode can't add their own
  face and read them. Pass `invalidateOnNewEnrollment = false` to keep them.
- **Testing note**: the iOS simulator's Keychain stores the access control but
  doesn't enforce it (a read with prompts forbidden still succeeds), so on iOS
  the protection can only be checked on a real device. The Android emulator
  enforces it.

### Permissions

```kotlin
when (val status = Permissions().request(Permission.Camera)) {
    is PermissionStatus.Granted -> openCamera()
    PermissionStatus.Denied -> explainWhy()           // Android: may ask again
    PermissionStatus.Blocked -> offerSettings()       // only Settings can change it
    PermissionStatus.Restricted -> Unit               // iOS parental controls
    is PermissionStatus.NotDeclared -> error(status.message)
    PermissionStatus.NotDetermined -> Unit            // not asked (a request never returns this)
}
```

Camera, microphone, location (while in use, or always), notifications and photos.

- **Never asked vs. blocked**: iOS knows; Android doesn't, so Kmplete remembers
  whether it has asked. `status()` gives the same answer on both.
- **Reads the answer the way the system meant it**: on Android a first "no" is
  `Denied` (may ask again), a second is `Blocked`, and a dialog dismissed without
  an answer doesn't count. On iOS any "no" is `Blocked`: iOS never asks twice.
- **Partial grants are still grants**: `Granted(partial = ApproximateLocation)`
  or `Granted(partial = SelectedPhotos)`.
- **Background location in the right order**: `LocationAlways` asks for
  foreground location first, then the upgrade, on both platforms, including
  iOS's "Keep Only While Using", which sends the app no callback.
- **A missing manifest or Info.plist entry is `NotDeclared`**, naming the entry,
  instead of a silent denial (Android) or the app being ended (iOS).
  With the [Gradle plugin](#gradle-plugin), the entries are written for you.
- Android needs no setup: dialogs are registered on every activity as it's created.
- Most apps don't need `Photos`: the system photo picker needs no permission.

### Push

```kotlin
val push = Push()
when (val result = push.token()) {
    is TokenResult.Token -> server.register(result.token)   // .value, and .service: Fcm or Apns
    is TokenResult.NotConfigured -> error(result.message)    // names the missing setup
    is TokenResult.Failed -> retryLater()
}
push.opened.collect { message -> openScreenFor(message.data) }   // notification taps
```

- **One token API**: Firebase Cloud Messaging on Android; Apple's own push service
  on iOS, so the iOS app needs no Firebase SDK. An iOS app that does use Firebase
  calls `KmpletePush.shared.useFirebaseTokens()` and passes Firebase's token to
  `KmpletePush.shared.firebaseToken(_:)`; `token()` then gives that one, and the
  server sends through FCM for both platforms.
- **`tokens`** gives every new token, since the push service can replace one.
- **`messages`** gives pushes that reach the app while it runs: any push while it's in
  front, and silent (data-only) pushes. **`handleMessages { }`** is work the app
  must finish for each, such as a sync. Kmplete waits for it, 19 seconds by default
  (`handleMessages(timeout = 10.seconds) { }` to change it), then tells the system
  the app is done. The system allows only so long (Android 20 seconds, iOS 30), so a
  longer timeout is cut to `maxHandlerTime`. Set it at startup, since a silent push
  can start the app with no screen.
- **`opened`** gives each tapped notification once, including the one that started
  the app, and holds it until something collects. On Android, a tap on a
  notification the system showed carries only `data`: the system keeps the text.
- **`showInForeground`** (default true) shows a notification that arrives while the
  app is in front, as it would be in the background. Set it any time, such as
  `push.showInForeground = false` while a chat screen already shows new messages. On Android it uses the same
  channel and icon FCM would.
- Showing notifications needs the permission: `Permissions().request(Permission.Notifications)`.
  A token and silent pushes don't.

Setup:

- `kmplete { push() }` in the [Gradle plugin](#gradle-plugin) block, or
  `push(silent = true)` for silent pushes. It writes the Android permission, iOS's
  `aps-environment` entitlement, and for silent pushes the `remote-notification`
  background mode.
- **Android**: the app's `google-services.json` and the
  `com.google.gms.google-services` Gradle plugin, as for any Firebase app. Kmplete
  brings the messaging service; without the config, `token()` is `NotConfigured`.
- **iOS**: only the app delegate receives the token and silent pushes, so it hands
  them on. A SwiftUI app adds the delegate with `@UIApplicationDelegateAdaptor`:

  ```swift
  class AppDelegate: NSObject, UIApplicationDelegate {
      func application(_ application: UIApplication,
                       didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
          KmpletePush.shared.start()
          return true
      }
      func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
          KmpletePush.shared.didRegister(deviceToken: deviceToken)
      }
      func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
          KmpletePush.shared.didFailToRegister(error: error)
      }
      func application(_ application: UIApplication, didReceiveRemoteNotification userInfo: [AnyHashable: Any],
                       fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void) {
          KmpletePush.shared.didReceiveRemoteNotification(userInfo: userInfo) { completionHandler(.newData) }
      }
  }
  ```

  For Swift to see `KmpletePush`, the Kotlin framework exports the module
  (`export(...)` in the framework block, with an `api` dependency). `start()` makes
  Kmplete the notification center's delegate unless the app already has one; that
  delegate then calls `KmpletePush.shared.presentationOptions(_:)` and
  `didReceive(_:)` from its own methods.
- The simulator gets a real (sandbox) token and shows pushes sent with
  `xcrun simctl push`, but it doesn't wake the app for silent pushes sent that way.

### Native controls

```kotlin
KmpleteTextField(
    value = email,
    onValueChange = { email = it },
    kind = TextKind.Email,
    placeholder = "Email",
    imeAction = ImeAction.Next,
)
```

On iOS this is a real `UITextField`; on Android it's the Material field, which is
Android's own look. Compose's own text field on iOS draws its text itself, and
misses parts of iOS that the real field has: the iOS edit menu with AutoFill, the
floating cursor, "Use Strong Password", and VoiceOver reading it as a text field
rather than a text area.

- **One `kind` sets everything**: the keyboard, capitals, autocorrection, hiding the
  text, and the AutoFill hint. `Email`, `Username`, `Password`, `NewPassword`,
  `OneTimeCode`, `Phone`, `Name`, `Number`, `Decimal`, `Url`, or plain `Text`.
- **`style = TextFieldStyle.Themed`** uses Compose's Material field on both
  platforms, following your `MaterialTheme`. It's that same field with the `kind`
  settings added, so a screen can switch styles with one argument.
- **Focus works across both**: `Modifier.focusRequester` works, and Next moves
  between Kmplete fields and Compose fields in either direction.
- **Turning an edit down works**: if `onValueChange` doesn't change `value`, the
  field puts the text back, as Compose's field does.
- **Follows the iOS text size and dark mode**, like any iOS control. An app that
  sets its own light or dark look sets it on its window
  (`overrideUserInterfaceStyle`), so the fields match.
- **More than one line**: `minLines = 3, maxLines = 6` grows the field with the text,
  then scrolls; on iOS it's then a real `UITextView`, with a placeholder and the
  same look. Return adds a line, unless `imeAction` is set (Done, Next, …): then it
  runs the action, as in Compose. It stays above the keyboard as it grows.
  Passwords are one line only.
- On iPhone the number and decimal pads have no Return key.

## Gradle plugin

Declare what the app uses once, in the module that depends on the Kmplete modules
(in a KMP app, the shared module). The plugin writes the Android permissions, the
Info.plist texts and background modes, and the iOS entitlements.

```kotlin
plugins {
    id("io.github.dbkellogg.kmplete")
}

kmplete {
    permissions {
        camera("Scan documents with the camera.")
        location(whenInUse = "Show places near you.", always = "Record your route while the app is closed.")
        notifications()
        photos("Add photos to your notes.")
    }
    biometrics("Sign in with Face ID.")
    push(silent = true)
    ios {
        infoPlist = file("../iosApp/Info.plist")
        entitlements = file("../iosApp/App.entitlements")
    }
}
```

- **Android**: the permissions go into the module's merged manifest, and Android's
  manifest merger carries them into the app. Nothing to check in.
- **iOS**: `./gradlew kmpleteSyncIos` writes the texts into the app's checked-in
  Info.plist, and entitlements into its `.entitlements` file, and leaves their other
  keys alone. `kmpleteCheckIos` fails when a file is out of date; it runs with
  `check` and when Xcode builds the Kotlin framework. The files are written exactly
  as Xcode writes them, so Xcode touching them leaves no diff.
- **Entitlements**: `ios { entitlements = file(...) }` names the file the Xcode
  project's `CODE_SIGN_ENTITLEMENTS` points at; the sync creates it if needed. Push
  writes `aps-environment` as `development`; Xcode sets `production` when it
  exports for the App Store. Background modes are added to `UIBackgroundModes`
  beside the app's own.
- **Modules declare their own needs.** Each module publishes a `kmplete-needs.json`
  (as one more Gradle variant), and the plugin reads them from the app's
  dependencies. A module whose needs aren't met fails the build with the fix:

  ```
  kmplete-biometrics needs "faceId": kmplete { biometrics("…") }
  ```

- **Anything else**: `android { permission("android.permission.VIBRATE") }` and
  `ios { plist("UIBackgroundModes", listOf("audio")) }`.
- **Taking something out of the block takes it out of the app.** Remove `camera(...)`
  or a `plist(...)` key, or drop a Kmplete module, and its keys, background modes and
  entitlements leave the files on the next sync. Keys the plugin never wrote are left alone. To know what it wrote,
  the plugin keeps a list in `kmplete-info-plist-keys.txt` beside the build file:
  commit it. (Not beside Info.plist: Xcode copies files there into the app.) A
  stale key matters: App Review rejects background modes an app doesn't use.
- Info.plist must be XML (Xcode's default). Comments in it are dropped, as Apple's
  `plutil` and PlistBuddy drop them.

## Building

- **JVM tests**: `./gradlew testAndroidHostTest`
- **Device tests** (the real Keystore; needs an emulator or phone): `./gradlew connectedAndroidDeviceTest`
- **iOS tests** (macOS, with a simulator booted): `./gradlew iosSimulatorArm64AppTest`
- **Gradle plugin tests** (builds real Android projects; needs the Android SDK): `./gradlew -p kmplete-gradle-plugin test`
- **Sample app**: `sample/androidApp`, and `sample/iosApp` (run `xcodegen` there first).
  For push on Android, put your own Firebase project's `google-services.json` in
  `sample/androidApp/` (git ignores it); the app builds without it.

### Why iOS tests run inside an app

Kotlin/Native's `iosSimulatorArm64Test` starts the test binary as a bare process.
A bare process has no app container and no entitlements, so the Keychain turns it
away (`errSecNotAvailable`, then `errSecMissingEntitlement`).
`iosSimulatorArm64AppTest` links the test binary with an `__entitlements` section
(the way Xcode does it for simulator builds), wraps it in a minimal `.app`,
installs and launches it on the simulator, and reads the results from its
console. See [`build-logic/src/main/kotlin/IosSimulatorAppTest.kt`](build-logic/src/main/kotlin/IosSimulatorAppTest.kt).

## Licence

Apache License 2.0. See [LICENSE](LICENSE).

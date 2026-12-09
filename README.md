# Kmplete

The missing pieces for Kotlin Multiplatform apps.

> Work in progress. Nothing is published yet.

Kmplete is three things that work together:

1. **Modules**: one Kotlin API for the platform features every app needs, backed by
   the real Android and iOS SDKs.
2. **Gradle plugin** (planned): declare permissions, push, deep links and the like
   once; the plugin writes the AndroidManifest entries, Info.plist keys and
   entitlements. Each module declares what it needs, so adding a module configures
   the app.
3. **Native controls** (planned): Compose components that use real UIKit controls
   on iOS and Material on Android, behind one API.

## Modules

| Module | What it does | Status |
|---|---|---|
| `kmplete-storage` | Encrypted key-value storage | Built |
| `kmplete-biometrics` | Face ID, Touch ID, Android biometrics, and biometric-protected secrets | Built |
| `kmplete-permissions` | Ask for and check permissions | Planned |
| `kmplete-push` | Push notifications (FCM and APNs) | Planned |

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

## Building

- **JVM tests**: `./gradlew testAndroidHostTest`
- **Device tests** (the real Keystore; needs an emulator or phone): `./gradlew connectedAndroidDeviceTest`
- **iOS tests** (macOS, with a simulator booted): `./gradlew iosSimulatorArm64AppTest`
- **Sample app**: `sample/androidApp`, and `sample/iosApp` (run `xcodegen` there first)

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

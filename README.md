# Kmplete

The missing pieces for Kotlin Multiplatform apps.

> Work in progress. Nothing is published yet.

Kmplete is three things that work together:

1. **Modules**: one Kotlin API for the platform features every app needs
   (push notifications, secure storage, biometrics, permissions), backed by the
   real Android and iOS SDKs.
2. **Gradle plugin**: declare permissions, push, deep links and the like once; the
   plugin writes the AndroidManifest entries, Info.plist keys and entitlements.
   Each module declares what it needs, so adding a module configures the app.
3. **Native controls**: Compose components that use real UIKit controls on iOS
   and Material on Android, behind one API.

## Licence

Apache License 2.0. See [LICENSE](LICENSE).

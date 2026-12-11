// The sample's Android app.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firebase config is each developer's own and stays out of this public repo
// (.gitignore). Without it the app still builds; Push().token() then answers
// NotConfigured. With it, push works end to end.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

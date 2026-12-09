package io.github.dbkellogg.kmplete.biometrics

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultLauncher
import androidx.biometric.registerForAuthenticationResult
import androidx.startup.Initializer
import io.github.dbkellogg.kmplete.core.KmpleteInitializer
import kotlinx.coroutines.CancellableContinuation
import java.util.WeakHashMap
import kotlin.coroutines.resume

/**
 * A prompt launcher for every ComponentActivity, registered as it's created.
 *
 * androidx.biometric only lets an activity register for results before it
 * starts, like the Activity Result APIs. Registering every activity at creation
 * means apps don't have to.
 *
 * One prompt at a time, app-wide. The result goes to whichever activity's launcher
 * delivers it, so a rotation while the prompt is up still reaches the caller.
 */
internal object PromptLaunchers : Application.ActivityLifecycleCallbacks {
    // Main thread only.
    private val launchers = WeakHashMap<Activity, AuthenticationResultLauncher>()
    private var pending: CancellableContinuation<AuthenticationResult?>? = null

    fun launcherFor(activity: Activity): AuthenticationResultLauncher? = launchers[activity]

    /** False if another prompt is already waiting. */
    fun start(continuation: CancellableContinuation<AuthenticationResult?>): Boolean {
        if (pending?.isActive == true) return false
        pending = continuation
        return true
    }

    fun cancel(launcher: AuthenticationResultLauncher) {
        // invokeOnCancellation can run on any thread.
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            pending = null
            launcher.cancel()
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity is ComponentActivity) {
            launchers[activity] =
                activity.registerForAuthenticationResult { result ->
                    pending?.let {
                        pending = null
                        if (it.isActive) it.resume(result)
                    }
                }
        }
    }

    override fun onActivityDestroyed(activity: Activity) {
        launchers.remove(activity)
    }

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}

/** Starts [PromptLaunchers] with the app, after Kmplete itself. */
public class BiometricsInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(PromptLaunchers)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = listOf(KmpleteInitializer::class.java)
}

package io.github.dbkellogg.kmplete.core

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import java.lang.ref.WeakReference

/**
 * Kmplete's hold on the Android app.
 *
 * Apps don't need to call anything: [KmpleteInitializer] runs at startup through
 * androidx.startup. An app that has turned androidx.startup off calls [init] from
 * `Application.onCreate` instead.
 */
@OptIn(KmpleteInternalApi::class)
public object Kmplete {
    private var context: Context? = null
    private var resumed: WeakReference<Activity>? = null
    private val channels = mutableListOf<ActivityResultChannel<*, *>>()

    /** Sets Kmplete up. Safe to call more than once; later calls do nothing. */
    public fun init(context: Context) {
        synchronized(this) {
            if (this.context != null) return
            val app = context.applicationContext as Application
            this.context = app
            app.registerActivityLifecycleCallbacks(ActivityTracker())
        }
    }

    /** The application context. */
    @KmpleteInternalApi
    public val applicationContext: Context
        get() =
            context ?: error(
                "Kmplete isn't set up. It sets itself up through androidx.startup; " +
                    "if your app turns that off, call Kmplete.init(context) in Application.onCreate.",
            )

    /** Registers [channel] on every ComponentActivity created from now on. */
    @KmpleteInternalApi
    public fun register(channel: ActivityResultChannel<*, *>) {
        synchronized(this) { channels += channel }
    }

    /** The activity currently in front of the user, if any. */
    @KmpleteInternalApi
    public val currentActivity: Activity?
        get() = resumed?.get()

    private class ActivityTracker : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) {
            resumed = WeakReference(activity)
        }

        override fun onActivityPaused(activity: Activity) {
            if (resumed?.get() === activity) resumed = null
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity is ComponentActivity) channels.forEach { it.attach(activity) }
        }

        override fun onActivityStarted(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) {
            channels.forEach { it.detach(activity) }
        }
    }
}

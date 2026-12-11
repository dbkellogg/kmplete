package io.github.dbkellogg.kmplete.push

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.util.Consumer
import androidx.startup.Initializer
import io.github.dbkellogg.kmplete.core.KmpleteInitializer

/**
 * Watches the app's activities for the intent a notification tap opens them
 * with, so [Push.opened] gets the tap whether the app was running or not.
 * Registered in this module's manifest; runs at startup through androidx.startup.
 */
public class PushInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(TapReader)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = listOf(KmpleteInitializer::class.java)
}

private object TapReader : Application.ActivityLifecycleCallbacks {
    private val onNewIntent = Consumer<Intent> { read(it) }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) {
        // Created again (after rotation, say): the tap was read the first time.
        if (savedInstanceState == null) read(activity.intent)
        (activity as? ComponentActivity)?.addOnNewIntentListener(onNewIntent)
    }

    override fun onActivityDestroyed(activity: Activity) {
        (activity as? ComponentActivity)?.removeOnNewIntentListener(onNewIntent)
    }

    private fun read(intent: Intent?) {
        val extras = intent?.extras ?: return
        val map = extras.keySet().associateWith { @Suppress("DEPRECATION") extras.get(it) }
        AndroidMessages.fromTapExtras(map)?.let(hub::tapped)
    }

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit
}

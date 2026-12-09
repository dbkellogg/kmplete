package io.github.dbkellogg.kmplete.core

import android.app.Activity
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.WeakHashMap
import kotlin.coroutines.resume

/**
 * A way to start something that answers through an activity (a permission
 * dialog, a biometric prompt) from code that has no activity, as a suspend call.
 *
 * Android only lets an activity register for results before it starts. Kmplete
 * registers every channel on every [ComponentActivity] as it's created, so apps
 * don't have to. One request at a time per channel; the answer goes to whichever
 * activity's registration delivers it, so a rotation mid-request still reaches the caller.
 *
 * Create channels in an androidx.startup Initializer that depends on
 * [KmpleteInitializer], and pass them to [Kmplete.register], so they exist before
 * the first activity.
 */
@KmpleteInternalApi
public class ActivityResultChannel<I, O>(
    private val register: (activity: ComponentActivity, onResult: (O) -> Unit) -> Launcher<I>,
) {
    /** What registering returns: how to start a request and, where possible, cancel it. */
    public interface Launcher<I> {
        public fun launch(input: I)

        public fun cancel() {}
    }

    public sealed interface Outcome<out O> {
        public data class Result<O>(val value: O) : Outcome<O>

        /** No ComponentActivity is in front of the user. */
        public data object NoActivity : Outcome<Nothing>

        /** Another request on this channel hasn't been answered yet. */
        public data object Busy : Outcome<Nothing>
    }

    // Main thread only.
    private val launchers = WeakHashMap<Activity, Launcher<I>>()
    private var pending: CancellableContinuation<O>? = null

    internal fun attach(activity: ComponentActivity) {
        launchers[activity] =
            register(activity) { result ->
                pending?.let {
                    pending = null
                    if (it.isActive) it.resume(result)
                }
            }
    }

    internal fun detach(activity: Activity) {
        launchers.remove(activity)
    }

    /** Starts [input] over the activity in front, and waits for the answer. Cancelling cancels it where the platform can. */
    public suspend fun launch(input: I): Outcome<O> =
        withContext(Dispatchers.Main.immediate) {
            val activity = Kmplete.currentActivity ?: return@withContext Outcome.NoActivity
            val launcher = launchers[activity] ?: return@withContext Outcome.NoActivity
            if (pending?.isActive == true) return@withContext Outcome.Busy
            val result =
                suspendCancellableCoroutine { continuation ->
                    pending = continuation
                    continuation.invokeOnCancellation {
                        Handler(Looper.getMainLooper()).post {
                            if (pending === continuation) pending = null
                            launcher.cancel()
                        }
                    }
                    launcher.launch(input)
                }
            Outcome.Result(result)
        }
}

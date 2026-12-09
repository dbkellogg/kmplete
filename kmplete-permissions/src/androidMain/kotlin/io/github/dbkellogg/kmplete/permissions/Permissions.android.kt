package io.github.dbkellogg.kmplete.permissions

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.startup.Initializer
import io.github.dbkellogg.kmplete.core.ActivityResultChannel
import io.github.dbkellogg.kmplete.core.Kmplete
import io.github.dbkellogg.kmplete.core.KmpleteInitializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual fun platformPermissions(): Permissions = AndroidPermissions(Kmplete.applicationContext)

internal class AndroidPermissions(private val context: Context) : Permissions {
    private val sdk = Build.VERSION.SDK_INT
    private val asked = context.getSharedPreferences("kmplete_permissions", Context.MODE_PRIVATE)

    override suspend fun status(permission: Permission): PermissionStatus {
        val rule = ruleFor(permission, sdk) ?: return notificationsSwitch()
        notDeclared(rule)?.let { return it }
        return statusWithoutAsking(granted(rule), asked.getBoolean(permission.name, false), rationale(rule))
    }

    override suspend fun request(permission: Permission): PermissionStatus {
        val rule = ruleFor(permission, sdk) ?: return notificationsSwitch()
        notDeclared(rule)?.let { return it }
        granted(rule)?.let { if (it.partial == null) return it }

        if (permission == Permission.LocationAlways && sdk >= 29) {
            // Background location can only be asked for once foreground location is granted, approximate or not.
            if (status(Permission.Location) !is PermissionStatus.Granted) {
                val foreground = request(Permission.Location)
                if (foreground !is PermissionStatus.Granted) return foreground
            }
        }
        val rationaleBefore = rationale(rule)
        if (granted(rule) == null && statusWithoutAsking(null, asked.getBoolean(permission.name, false), rationaleBefore) == PermissionStatus.Blocked) {
            return PermissionStatus.Blocked
        }

        val started = SystemClock.elapsedRealtime()
        val outcome = permissionChannel.launch((rule.required + rule.optional.filter(::declared)).toTypedArray())
        if (outcome !is ActivityResultChannel.Outcome.Result) return status(permission)
        val result = answer(granted(rule), rationaleBefore, rationale(rule), SystemClock.elapsedRealtime() - started)
        if (result.rememberAsked) withContext(Dispatchers.IO) { asked.edit().putBoolean(permission.name, true).commit() }
        return result.status
    }

    override fun openSettings() {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun granted(rule: AndroidRule) =
        rule.grant { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** Whether the system would still show the dialog with an explanation; false with no activity in front. */
    private fun rationale(rule: AndroidRule): Boolean {
        val activity = Kmplete.currentActivity ?: return false
        return (rule.required + rule.optional).any { declared(it) && activity.shouldShowRequestPermissionRationale(it) }
    }

    /** Before Android 13, notifications are just the Settings switch. */
    private fun notificationsSwitch(): PermissionStatus =
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) PermissionStatus.Granted() else PermissionStatus.Blocked

    private fun notDeclared(rule: AndroidRule): PermissionStatus.NotDeclared? =
        rule.required.firstOrNull { !declared(it) }?.let {
            PermissionStatus.NotDeclared(
                entry = it,
                message = "AndroidManifest.xml has no <uses-permission android:name=\"$it\" />; Android denies the request without asking.",
            )
        }

    private val declaredPermissions: Set<String> by lazy {
        val info =
            if (sdk >= 33) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            }
        info.requestedPermissions?.toSet().orEmpty()
    }

    private fun declared(permission: String) = permission in declaredPermissions
}

/** The permission dialog, registered on every activity by kmplete-core. */
internal val permissionChannel =
    ActivityResultChannel<Array<String>, Map<String, Boolean>> { activity, onResult ->
        val launcher = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onResult(it) }
        object : ActivityResultChannel.Launcher<Array<String>> {
            override fun launch(input: Array<String>) = launcher.launch(input)
        }
    }

/** Registers [permissionChannel] with the app, after Kmplete itself. */
public class PermissionsInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        Kmplete.register(permissionChannel)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = listOf(KmpleteInitializer::class.java)
}

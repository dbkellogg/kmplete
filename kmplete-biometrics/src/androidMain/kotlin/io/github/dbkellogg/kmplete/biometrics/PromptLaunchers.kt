package io.github.dbkellogg.kmplete.biometrics

import android.content.Context
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.registerForAuthenticationResult
import androidx.startup.Initializer
import io.github.dbkellogg.kmplete.core.ActivityResultChannel
import io.github.dbkellogg.kmplete.core.Kmplete
import io.github.dbkellogg.kmplete.core.KmpleteInitializer

/** The biometric prompt, registered on every activity by kmplete-core. */
internal val promptChannel =
    ActivityResultChannel<AuthenticationRequest, AuthenticationResult> { activity, onResult ->
        val launcher = activity.registerForAuthenticationResult { onResult(it) }
        object : ActivityResultChannel.Launcher<AuthenticationRequest> {
            override fun launch(input: AuthenticationRequest) = launcher.launch(input)

            override fun cancel() = launcher.cancel()
        }
    }

/** Registers [promptChannel] with the app, after Kmplete itself. */
public class BiometricsInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        Kmplete.register(promptChannel)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = listOf(KmpleteInitializer::class.java)
}

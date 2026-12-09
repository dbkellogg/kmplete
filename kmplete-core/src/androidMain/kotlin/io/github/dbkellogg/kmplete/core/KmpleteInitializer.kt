package io.github.dbkellogg.kmplete.core

import android.content.Context
import androidx.startup.Initializer

/** Sets [Kmplete] up when the app starts. Registered in this module's manifest. */
public class KmpleteInitializer : Initializer<Kmplete> {
    override fun create(context: Context): Kmplete {
        Kmplete.init(context)
        return Kmplete
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}

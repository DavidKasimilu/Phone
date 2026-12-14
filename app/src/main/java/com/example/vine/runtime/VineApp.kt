package com.example.vine.runtime

import android.app.Application
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.res.Resources
import android.os.Looper
import com.example.vine.VineClone
import java.io.File

/** A clone loaded into this process: its code, resources and Context. */
class VineApp(
    val clone: VineClone,
    val info: ApplicationInfo,
    val loader: ClassLoader,
    val resources: Resources,
    val guest: VineGuest,
    val context: VineContext,
    val abi: String?,
    val apks: List<File>,
) {
    val application: Application? get() = guest.application

    /** Builds and starts the clone's Application object. Must run on the main thread. */
    @Synchronized
    fun createApplication(): Application {
        guest.application?.let { return it }
        check(Looper.myLooper() == Looper.getMainLooper()) { "main thread only" }

        val cls = loader.loadClass(info.className ?: "android.app.Application")
        val ctor = cls.getDeclaredConstructor().apply { isAccessible = true }
        val app = ctor.newInstance() as Application

        // Same call the system makes: gives the Application its base Context
        val attach = ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", android.content.Context::class.java)
        attach.isAccessible = true
        attach.invoke(app, context)

        guest.application = app
        try {
            app.onCreate()
        } catch (t: Throwable) {
            guest.application = null
            throw t
        }
        return app
    }
}

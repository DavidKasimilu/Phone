package com.example.vine.runtime

import android.app.Application
import android.content.ContentProvider
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import android.content.res.Resources
import android.os.Looper
import android.util.Log
import com.example.vine.VineClone
import java.io.File

/** A clone loaded into this process: its code, resources, Context, screens and providers. */
class VineApp(
    val clone: VineClone,
    val info: ApplicationInfo,
    loader0: ClassLoader,
    resources0: Resources,
    val guest: VineGuest,
    val context: VineContext,
    val abi: String?,
    val apks: List<File>,
    val activities: Map<String, ActivityInfo>,
    val providers: List<ProviderInfo>,
    val services: Map<String, ServiceInfo>,
    val launcherClass: String?,
) {
    /** Engine 1 builds these itself; with engine 2 they become the ones Android built. */
    val loader: ClassLoader get() = guest.loader
    val resources: Resources get() = guest.resources
    @Volatile var engine2 = false
    /** The bolt icon: stub pool, launch flags and identity layer. Off = the plain launch path. */
    @Volatile var beta = false

    val application: Application? get() = guest.application
    val providerInstances = ArrayList<ContentProvider>()

    fun activityInfo(cls: String): ActivityInfo? = activities[cls]
    fun serviceInfo(cls: String): ServiceInfo? = services[cls]

    /**
     * Builds and starts the clone's Application: gives it its Context, starts its content
     * providers (Firebase and many SDKs initialise there), then runs onCreate. Main thread only.
     */
    @Synchronized
    fun createApplication(): Application {
        guest.application?.let { return it }
        check(!engine2) { "engine 2 starts the app itself" }
        check(Looper.myLooper() == Looper.getMainLooper()) { "main thread only" }

        val cls = loader.loadClass(info.className ?: "android.app.Application")
        val ctor = cls.getDeclaredConstructor().apply { isAccessible = true }
        val app = ctor.newInstance() as Application

        val attach = ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", android.content.Context::class.java)
        attach.isAccessible = true
        attach.invoke(app, context)
        guest.application = app

        try {
            installProviders()
            app.onCreate()
        } catch (t: Throwable) {
            guest.application = null
            providerInstances.clear()
            throw t
        }
        return app
    }

    private fun installProviders() {
        providers.filter { it.enabled }.sortedByDescending { it.initOrder }.forEach { pi ->
            try {
                val p = loader.loadClass(pi.name).getDeclaredConstructor()
                    .apply { isAccessible = true }.newInstance() as ContentProvider
                pi.applicationInfo = info
                p.attachInfo(context, pi)
                providerInstances += p
                if (beta) VineIdentity.registerProvider(this, p, pi)
            } catch (t: Throwable) {
                // A broken provider should not stop the app from starting
                Log.w("Vine", "provider ${pi.name} failed", t)
                VineReports.append(
                    com.example.vine.VineStore(VineHost.app), clone.id, "swallowed.txt",
                    "provider " + pi.name + " failed:\n" + Log.getStackTraceString(t).take(900),
                )
            }
        }
    }
}

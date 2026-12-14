package com.example.vine.runtime

import android.app.job.JobInfo
import android.content.ComponentName
import android.util.Log
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * Android refuses some calls a clone makes because they name the clone's package, which is not
 * the identity this process runs under. These guards answer the harmless ones locally.
 */
object VineSystemHooks {
    private const val TAG = "Vine"

    private fun call(real: Any, m: java.lang.reflect.Method, args: Array<Any?>?): Any? {
        val a = args ?: emptyArray<Any?>()
        try {
            return m.invoke(real, *a)
        } catch (e: InvocationTargetException) {
            throw e.cause ?: e
        }
    }

    /** Package manager: "enable/disable this component" for the clone's own components is accepted and ignored. */
    fun installPackageManagerGuard(guestPkg: String) {
        try {
            val at = Class.forName("android.app.ActivityThread")
            val real = at.getDeclaredMethod("getPackageManager").apply { isAccessible = true }.invoke(null) ?: return
            if (Proxy.isProxyClass(real.javaClass)) return
            val iface = Class.forName("android.content.pm.IPackageManager")
            val proxy = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface), InvocationHandler { _, m, args ->
                val first = args?.firstOrNull()
                if (m.name == "setComponentEnabledSetting" && first is ComponentName && first.packageName == guestPkg) {
                    null
                } else {
                    call(real, m, args)
                }
            })
            at.getDeclaredField("sPackageManager").apply { isAccessible = true }.set(null, proxy)
            val appPm = VineHost.app.packageManager
            Class.forName("android.app.ApplicationPackageManager").getDeclaredField("mPM")
                .apply { isAccessible = true }.set(appPm, proxy)
        } catch (t: Throwable) {
            Log.w(TAG, "package manager guard not installed", t)
        }
    }

    /** Job scheduler: jobs of the clone's own services are accepted but not scheduled (yet). */
    fun guardJobScheduler(scheduler: Any, guestPkg: String) {
        try {
            var c: Class<*>? = scheduler.javaClass
            while (c != null) {
                for (f in c.declaredFields) {
                    if (f.type.name != "android.app.job.IJobScheduler") continue
                    f.isAccessible = true
                    val real = f.get(scheduler) ?: return
                    if (Proxy.isProxyClass(real.javaClass)) return
                    val proxy = Proxy.newProxyInstance(f.type.classLoader, arrayOf(f.type), InvocationHandler { _, m, args ->
                        val job = args?.firstOrNull { it is JobInfo } as? JobInfo
                        val schedules = m.name == "schedule" || m.name == "enqueue" || m.name == "scheduleAsPackage"
                        if (job != null && schedules && job.service.packageName == guestPkg) {
                            1 // JobScheduler.RESULT_SUCCESS
                        } else {
                            call(real, m, args)
                        }
                    })
                    f.set(scheduler, proxy)
                    return
                }
                c = c.superclass
            }
        } catch (t: Throwable) {
            Log.w(TAG, "job scheduler guard not installed", t)
        }
    }
}

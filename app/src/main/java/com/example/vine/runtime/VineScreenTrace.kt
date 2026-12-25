package com.example.vine.runtime

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import com.example.vine.VineStore
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * Writes screens.txt for a clone on the installed-app path: each screen opening and closing, and
 * the code that asked for a close. A screen that shuts itself raises no error, so without this
 * nothing explains why it went away.
 */
object VineScreenTrace {
    @Volatile private var hooked = false

    fun note(cloneId: String, line: String) {
        runCatching {
            VineReports.append(
                VineStore(VineHost.app), cloneId, "screens.txt",
                (System.currentTimeMillis() % 100000).toString() + " " + line,
            )
        }
    }

    fun install(cloneId: String, application: Application) {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private fun seen(what: String, a: Activity) =
                note(cloneId, what + " " + a.javaClass.simpleName + "@" + Integer.toHexString(System.identityHashCode(a)))

            override fun onActivityCreated(a: Activity, state: Bundle?) = seen(
                "created root=" + a.isTaskRoot + " action=" + a.intent?.action +
                    " categories=" + a.intent?.categories + " restored=" + (state != null),
                a,
            )
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) = seen("shown", a)
            override fun onActivityPaused(a: Activity) = seen("paused finishing=" + a.isFinishing, a)
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, out: Bundle) {}
            override fun onActivityDestroyed(a: Activity) =
                seen("destroyed finishing=" + a.isFinishing + " configChange=" + a.isChangingConfigurations, a)
        })
        try {
            traceCloses(cloneId)
        } catch (t: Throwable) {
            Log.w("Vine", "screen closes not traced", t)
            note(cloneId, "closes not traced: " + t.javaClass.simpleName + " " + t.message)
        }
    }

    /**
     * Every finish() goes to Android through one object, so it is watched there. No public API
     * reports who called finish(), and Android may refuse this private one: install() catches
     * that and writes it to screens.txt, so the lint error that stops the build is silenced here.
     */
    @android.annotation.SuppressLint("BlockedPrivateApi", "PrivateApi", "DiscouragedPrivateApi")
    @Synchronized
    private fun traceCloses(cloneId: String) {
        if (hooked) return
        val singleton = Class.forName("android.app.ActivityClient").getDeclaredField("INTERFACE_SINGLETON")
            .apply { isAccessible = true }.get(null)!!
        val type = Class.forName("android.util.Singleton")
        type.getDeclaredMethod("get").apply { isAccessible = true }.invoke(singleton)
        val field = type.getDeclaredField("mInstance").apply { isAccessible = true }
        val real = field.get(singleton)!!
        val iface = Class.forName("android.app.IActivityClientController")
        val proxy = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface), InvocationHandler { _, m, a ->
            if (m.name.startsWith("finish") || m.name == "moveActivityTaskToBack") {
                val from = Throwable().stackTrace.drop(1).take(18).joinToString("\n") { "  at $it" }
                note(cloneId, "asked: " + m.name + "\n" + from)
            }
            try {
                m.invoke(real, *(a ?: emptyArray()))
            } catch (e: InvocationTargetException) {
                throw e.cause ?: e
            }
        })
        field.set(singleton, proxy)
        hooked = true
    }
}

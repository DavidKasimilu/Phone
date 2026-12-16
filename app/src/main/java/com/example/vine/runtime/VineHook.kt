package com.example.vine.runtime

import android.app.Instrumentation
import android.content.Context

/** Swaps the process Instrumentation for VineInstrumentation so clone screens can be created. */
object VineHook {
    @Volatile private var installed = false

    @Synchronized
    fun install(ctx: Context) {
        VineLaunch.hostPkg = ctx.applicationContext.packageName
        if (installed) return
        val atClass = Class.forName("android.app.ActivityThread")
        val thread = atClass.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
        val field = atClass.getDeclaredField("mInstrumentation").apply { isAccessible = true }
        val current = field.get(thread) as Instrumentation
        if (current !is VineInstrumentation) field.set(thread, VineInstrumentation(current))
        installed = true
        try {
            VineEngine2.installLaunchHook()
        } catch (t: Throwable) {
            android.util.Log.w("Vine", "engine 2 hook not installed", t)
        }
    }
}

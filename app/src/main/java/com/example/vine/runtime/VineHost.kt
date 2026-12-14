package com.example.vine.runtime

import android.app.Application
import android.os.Build
import android.util.Log
import com.example.vine.VineClone
import com.example.vine.VineStore

/**
 * Every clone runs in its own process (:v0 .. :v4). This knows which process we are in and,
 * inside a clone process, prepares it: hidden APIs, the launch hook and a crash recorder.
 */
object VineHost {
    const val SLOTS = 5

    /** -1 = the normal Phone app process */
    @Volatile var slot = -1
    @Volatile var currentClone: String? = null
    lateinit var app: Application

    private val steps = ArrayList<ProbeStep>()

    fun slotOf(processName: String?): Int {
        val n = processName ?: return -1
        val i = n.lastIndexOf(":v")
        if (i < 0) return -1
        return n.substring(i + 2).toIntOrNull()?.takeIf { it in 0 until SLOTS } ?: -1
    }

    fun onAppCreate(application: Application) {
        app = application
        val name = if (Build.VERSION.SDK_INT >= 28) Application.getProcessName() else null
        slot = slotOf(name)
        if (slot >= 0) initCloneProcess()
    }

    private fun initCloneProcess() {
        try {
            VineRuntime.ensureHiddenApis()
            VineHook.install(app)
        } catch (t: Throwable) {
            Log.e("Vine", "clone process init failed", t)
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                currentClone?.let {
                    VineReports.write(
                        VineStore(app), it, "crash.txt",
                        "thread ${thread.name}\n" + Log.getStackTraceString(error),
                    )
                }
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    @Synchronized
    fun logStep(store: VineStore, clone: VineClone, step: ProbeStep) {
        steps.removeAll { it.id == step.id }
        steps.add(step)
        VineReports.write(store, clone.id, "report.txt", ProbeReport(steps.toList()).text(clone.label))
    }

    @Synchronized
    fun resetSteps() = steps.clear()
}

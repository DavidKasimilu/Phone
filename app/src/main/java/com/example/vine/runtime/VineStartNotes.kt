package com.example.vine.runtime

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Process
import com.example.vine.VineStore
import java.io.File
import java.lang.reflect.Modifier

/**
 * Written to start.txt once a clone's Application has started. An app that quietly skips part of
 * its setup raises no error, so this records what it was told about itself, what its
 * Application object holds, and the warnings it logged while starting.
 */
object VineStartNotes {
    /**
     * [later] reads the system log on its own thread, so a launch does not wait for it. A failed
     * start passes false: that process is about to die, and the log has to be on disk first.
     */
    fun write(store: VineStore, app: VineApp, later: Boolean = false) {
        val out = StringBuilder()
        section(out, "process") {
            val cmdline = File("/proc/self/cmdline").readText().trim('\u0000', ' ')
            val am = VineHost.app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val listed = am.runningAppProcesses?.firstOrNull { it.pid == Process.myPid() }?.processName
            "application=" + Application.getProcessName() + " cmdline=" + cmdline + " running list=" + listed
        }
        section(out, "application fields") {
            val application = app.application ?: return@section "no application"
            val lines = ArrayList<String>()
            var c: Class<*>? = application.javaClass
            while (c != null && c != Application::class.java) {
                for (f in c.declaredFields) {
                    if (Modifier.isStatic(f.modifiers) || f.type.isPrimitive) continue
                    f.isAccessible = true
                    lines += c.simpleName + "." + f.name + " = " + (f.get(application)?.javaClass?.name ?: "null")
                }
                c = c.superclass
            }
            lines.take(40).joinToString("\n")
        }
        section(out, "resource classes") {
            val application = app.application ?: return@section "no application"
            "application=" + application.resources.javaClass.name +
                " base=" + (application as android.content.ContextWrapper).baseContext.resources.javaClass.name
        }
        section(out, "main thread hook") {
            val at = Class.forName("android.app.ActivityThread")
            val thread = at.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
            val handler = at.getDeclaredField("mH").apply { isAccessible = true }.get(thread)
            val field = Handler::class.java.getDeclaredField("mCallback").apply { isAccessible = true }
            field.get(handler)?.javaClass?.name ?: "none"
        }
        if (!later) {
            warnings(out)
            VineReports.write(store, app.clone.id, "start.txt", out.toString())
            return
        }
        // What is known already is saved at once, in case the clone dies in the next moment
        VineReports.write(store, app.clone.id, "start.txt", out.toString())
        Thread({
            warnings(out)
            VineReports.write(store, app.clone.id, "start.txt", out.toString())
        }, "VineStartNotes").start()
    }

    private fun warnings(out: StringBuilder) {
        section(out, "warnings while starting") {
            val p = ProcessBuilder("logcat", "-d", "-v", "brief", "--pid=" + Process.myPid(), "*:W")
                .redirectErrorStream(true).start()
            p.inputStream.bufferedReader().readLines()
                // Stack frames would push the messages themselves out of the report
                .filter { !it.contains("\tat ") }
                .takeLast(50)
                .joinToString("\n") { it.take(220) }
        }
    }

    private fun section(out: StringBuilder, title: String, body: () -> String) {
        out.append("-- ").append(title).append('\n')
        out.append(
            try {
                body()
            } catch (t: Throwable) {
                "not read: " + t.javaClass.simpleName + " " + t.message
            },
        ).append('\n')
    }
}

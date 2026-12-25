package com.example.vine.runtime

import android.app.Application
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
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
        // Two processes may not share one WebView data folder; give each clone process its own
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                WebView.setDataDirectorySuffix("vine$slot")
            } catch (t: Throwable) {
                Log.w("Vine", "webview suffix not set", t)
            }
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Google Play services failures on a background thread end that thread only, not the clone
            if (thread !== Looper.getMainLooper().thread && isSwallowable(error)) {
                record(error, "ignored on background thread " + thread.name)
                return@setDefaultUncaughtExceptionHandler
            }
            try {
                currentClone?.let {
                    VineReports.write(
                        VineStore(app), it, "crash.txt",
                        "thread ${thread.name}\n" + Log.getStackTraceString(error) + diagnose(error),
                    )
                }
            } catch (_: Throwable) {
            }
            try {
                VineReports.writeGlobal(
                    VineStore(app),
                    "clone=" + currentClone + " slot=" + slot + " thread=" + thread.name + "\n" + Log.getStackTraceString(error),
                )
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
        installMainThreadGuard()
        VineWatchdog.start()
    }

    /**
     * Google Play services calls made on the main thread fail inside a clone because the system
     * does not know the clone's package name. Those failures are not needed for the app to run,
     * so they are logged and skipped instead of killing the clone. Everything else still crashes.
     */
    /** If the crash is a missing resource, say whether the clone's resources really lack it. */
    private fun diagnose(error: Throwable): String = try {
        val hex = generateSequence<Throwable>(error) { it.cause }.take(6)
            .mapNotNull { Regex("#0x([0-9a-fA-F]+)").find(it.message ?: "")?.groupValues?.get(1) }
            .firstOrNull()
        val app = currentClone?.let { VineRuntime.get(it) }
        if (hex == null || app == null) "" else {
            val name = try { app.resources.getResourceName(hex.toLong(16).toInt()) } catch (_: Throwable) { null }
            val files = app.apks.joinToString { it.name + ":" + it.length() / 1024 + "k" }
            "\nresource 0x" + hex + " in clone resources: " + (name ?: "NOT FOUND") + "\napks: " + files + "\n" +
                lookup(app, hex.toLong(16).toInt())
        }
    } catch (_: Throwable) {
        ""
    }

    /** Where a missing resource can and cannot be read from, to tell the possible causes apart. */
    private fun lookup(app: VineApp, id: Int): String {
        fun read(r: android.content.res.Resources): String = try {
            val v = android.util.TypedValue()
            r.getValue(id, v, true)
            "found " + v.string + " cookie=" + v.assetCookie
        } catch (t: Throwable) {
            "missing"
        }
        val out = StringBuilder("clone resources: " + read(app.resources) + "\nconfig: " + app.resources.configuration)
        runCatching {
            val am = android.content.res.AssetManager::class.java.getDeclaredConstructor()
                .apply { isAccessible = true }.newInstance()
            val add = android.content.res.AssetManager::class.java.getDeclaredMethod("addAssetPath", String::class.java)
                .apply { isAccessible = true }
            app.apks.forEach { add.invoke(am, it.path) }
            @Suppress("DEPRECATION")
            val fresh = android.content.res.Resources(am, this.app.resources.displayMetrics, this.app.resources.configuration)
            out.append("\nfresh resources: " + read(fresh))
        }
        runCatching {
            val installed = this.app.packageManager.getApplicationInfo(app.clone.pkg, 0)
            out.append("\ninstalled app resources: " + read(this.app.packageManager.getResourcesForApplication(installed)))
            out.append("\ninstalled splits: " + installed.splitSourceDirs?.joinToString { java.io.File(it).name })
        }
        VineResAdopt.live().filter { it.javaClass != android.content.res.Resources::class.java }.take(8).forEach {
            out.append("\nwrapper " + it.javaClass.name + ": " + read(it) + " from " +
                VineResAdopt.paths(it).joinToString { p -> p.substringAfterLast('/') })
        }
        return out.append('\n').toString()
    }

    private fun record(t: Throwable, title: String) {
        try {
            currentClone?.let {
                VineReports.append(VineStore(app), it, "swallowed.txt", title + ":\n" + Log.getStackTraceString(t).take(1500))
            }
        } catch (_: Throwable) {
        }
    }

    private fun installMainThreadGuard() {
        Handler(Looper.getMainLooper()).post {
            while (true) {
                try {
                    Looper.loop()
                } catch (t: Throwable) {
                    if (!isSwallowable(t)) throw t
                    try {
                        currentClone?.let {
                            VineReports.append(
                                VineStore(app), it, "swallowed.txt",
                                "ignored on main thread:\n" + Log.getStackTraceString(t).take(1500),
                            )
                        }
                    } catch (_: Throwable) {
                    }
                    // A screen that died while starting never appears: show why, not a blank page
                    if (brokeScreenStart(t)) showReport()
                }
            }
        }
    }

    private fun brokeScreenStart(t: Throwable): Boolean =
        generateSequence<Throwable>(t) { it.cause }.take(6).any { c ->
            c.stackTrace.any {
                it.className == "android.app.ActivityThread" && it.methodName in
                    setOf("performLaunchActivity", "handleStartActivity", "performResumeActivity", "handleResumeActivity")
            }
        }

    private fun showReport() {
        val id = currentClone ?: return
        runCatching {
            app.startActivity(
                android.content.Intent()
                    .setClassName(app.packageName, "com.example.vine.VineStub" + maxOf(slot, 0))
                    .putExtra("vine.report", id)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
        }
    }

    private val googlePrefixes = arrayOf(
        "com.google.android.gms", "com.google.firebase", "com.google.android.libraries.ads",
        "ads_mobile_sdk", "com.google.ads", "com.google.android.datatransport",
    )

    private fun isGoogleFrame(f: StackTraceElement): Boolean {
        val src = f.fileName ?: ""
        return googlePrefixes.any { f.className.startsWith(it) } || src.contains("com.google.android.gms")
    }

    private fun isSwallowable(t: Throwable): Boolean {
        val chain = generateSequence<Throwable>(t) { it.cause }.take(6).toList()
        if (chain.any { it.message?.contains("Unknown calling package name") == true }) return true
        // A Google SDK (ads, analytics, Play services) refused by the system because of the clone's name
        val security = chain.any { it is SecurityException }
        val google = chain.any { c ->
            googlePrefixes.any { c.javaClass.name.startsWith(it) } || c.stackTrace.take(40).any { isGoogleFrame(it) }
        }
        if (security && google) return true
        // Any SDK refused by the system purely because of the clone's package identity
        val identityMessages = arrayOf(
            "does not belong to uid", "Permission Denial", "not a member of uid",
            "Unknown calling package", "not in UID", "cannot schedule job", "Attempt to change component state",
        )
        if (security && chain.any { c -> identityMessages.any { c.message?.contains(it) == true } }) return true
        return chain.any { c -> c.stackTrace.take(8).any { isGoogleFrame(it) } }
    }

    /**
     * Many apps only start their real setup in their "main process", which they detect by
     * comparing the process name with their own package name. Make the clone process look like it.
     */
    fun spoofProcessName(pkg: String, cloneId: String) {
        try {
            val at = Class.forName("android.app.ActivityThread")
            val thread = at.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
            val bound = at.getDeclaredField("mBoundApplication").apply { isAccessible = true }.get(thread)
            bound.javaClass.getDeclaredField("processName").apply { isAccessible = true }.set(bound, pkg)
        } catch (t: Throwable) {
            Log.w("Vine", "process name not spoofed", t)
        }
        try {
            android.os.Process::class.java.getDeclaredMethod("setArgV0", String::class.java)
                .apply { isAccessible = true }.invoke(null, pkg)
        } catch (t: Throwable) {
            Log.w("Vine", "argv0 not set", t)
        }
        try {
            val now = Application.getProcessName() + if (Build.VERSION.SDK_INT >= 33) " / " + android.os.Process.myProcessName() else ""
            VineReports.append(VineStore(app), cloneId, "swallowed.txt", "diag: process name now " + now)
        } catch (_: Throwable) {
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

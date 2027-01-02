package com.example.vine.runtime

import android.app.Application
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ProviderInfo
import android.os.Handler
import android.os.Process
import android.util.Log
import com.example.vine.VineSettings
import com.example.vine.VineStore
import java.lang.reflect.InvocationTargetException

/**
 * Engine 2 (experimental, opt-in per clone).
 *
 * Engine 1 patches a clone's screens after Android has already built them. Engine 2 instead
 * launches the clone through Android's own app-loading path: the launch request for Vine's
 * placeholder screen is rewritten into a launch of the clone's real screen, carrying the clone's
 * own ApplicationInfo. Android then builds the clone's LoadedApk, class loader, resources,
 * Application and screens exactly as it does for an installed app, so nothing the app builds
 * early can end up reading the Phone app's files.
 *
 * Identity: the clone's ApplicationInfo gets the system uid. Android has a rule for system
 * components that are loaded into another app's process: system-service calls then use the
 * hosting app's real package name, while getPackageName() still answers with the clone's name.
 * Vine's own context wrapper sits on top for folders, external storage and services.
 */
object VineEngine2 {
    private const val TAG = "Vine"
    private val byPackage = HashMap<String, VineApp>()
    private val infos = HashMap<String, ApplicationInfo>()
    @Volatile private var hooked = false

    fun appFor(pkg: String?): VineApp? =
        if (pkg == null) null else synchronized(byPackage) { byPackage[pkg] }

    /** The real ContextImpl underneath any number of wrappers. */
    fun realBase(ctx: Context): Context {
        var c = ctx
        var n = 0
        while (c is ContextWrapper && n++ < 12) c = c.baseContext
        return c
    }

    private fun ApplicationInfo.put(name: String, value: Any?) {
        try {
            ApplicationInfo::class.java.getDeclaredField(name).apply { isAccessible = true }.set(this, value)
        } catch (t: Throwable) {
            Log.w(TAG, "ApplicationInfo.$name not set", t)
        }
    }

    /** The ApplicationInfo Android sees for this clone. */
    fun infoFor(app: VineApp): ApplicationInfo = synchronized(infos) {
        infos.getOrPut(app.clone.id) {
            val sandbox = app.guest.dataDir.path
            ApplicationInfo(app.info).apply {
                uid = Process.SYSTEM_UID
                dataDir = sandbox
                put("deviceProtectedDataDir", sandbox)
                put("credentialProtectedDataDir", sandbox)
                app.abi?.let { put("primaryCpuAbi", it) }
            }
        }
    }

    /** Watches the launch requests Android sends to this process. */
    @Synchronized
    fun installLaunchHook() {
        if (hooked) return
        val at = Class.forName("android.app.ActivityThread")
        val thread = at.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
        val handler = at.getDeclaredField("mH").apply { isAccessible = true }.get(thread) as Handler
        val callbackField = Handler::class.java.getDeclaredField("mCallback").apply { isAccessible = true }
        val previous = callbackField.get(handler) as Handler.Callback?
        val executeTransaction = Class.forName("android.app.ActivityThread\$H")
            .getDeclaredField("EXECUTE_TRANSACTION").apply { isAccessible = true }.getInt(null)
        callbackField.set(handler, Handler.Callback { msg ->
            if (msg.what == executeTransaction) {
                try {
                    rewriteTransaction(msg.obj)
                } catch (t: Throwable) {
                    Log.e(TAG, "engine 2 launch rewrite failed", t)
                }
            }
            previous?.handleMessage(msg) ?: false
        })
        hooked = true
    }

    /** Turns "open Vine's placeholder" into "open the clone's real screen" for engine 2 clones. */
    internal fun rewriteTransaction(tx: Any?) {
        if (tx == null) return
        for (item in transactionItems(tx)) {
            if (item == null || item.javaClass.name != "android.app.servertransaction.LaunchActivityItem") continue
            val intentField = item.javaClass.getDeclaredField("mIntent").apply { isAccessible = true }
            val infoField = item.javaClass.getDeclaredField("mInfo").apply { isAccessible = true }
            val stub = intentField.get(item) as? Intent ?: continue
            val cloneId = stub.getStringExtra(VineLaunch.X_CLONE) ?: continue
            if (!VineSettings.load(VineStore(VineHost.app), cloneId).engine2) continue

            VineHost.currentClone = cloneId
            val vine = VineLaunch.ensureLoaded(cloneId) ?: continue
            val raw = stub.getStringExtra(VineLaunch.X_CLS)?.takeIf { it.isNotEmpty() } ?: vine.launcherClass ?: continue
            val cls = vine.activityInfo(raw)?.targetActivity ?: raw
            val activityInfo = vine.activityInfo(cls) ?: vine.activityInfo(raw) ?: continue

            val inner = VineLaunch.pendingIntent(stub.getLongExtra(VineLaunch.X_TOKEN, -1L))
                ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            inner.setClassName(vine.guest.pkg, cls)
            // Sharing the Phone app's window, this screen sits on top of Vine's. Apps (Instagram)
            // close a launcher screen that finds itself in that position, taking it for a second
            // copy of themselves, so it is not presented as a launcher start.
            if (!VineSettings.load(VineStore(VineHost.app), cloneId).ownTask &&
                inner.action == Intent.ACTION_MAIN && inner.hasCategory(Intent.CATEGORY_LAUNCHER)
            ) {
                inner.removeCategory(Intent.CATEGORY_LAUNCHER)
                inner.action = null
            }

            val e2 = infoFor(vine)
            val copy = ActivityInfo(activityInfo).apply { applicationInfo = e2 }
            synchronized(byPackage) { byPackage[vine.guest.pkg] = vine }
            vine.engine2 = true
            stub.component?.className?.let { VineStubs.remember(cls, it) }
            intentField.set(item, inner)
            infoField.set(item, copy)
            VineReports.append(VineStore(VineHost.app), cloneId, "boot.txt", "engine2 launch -> $cls")
        }
    }

    /** Android 14 lists the launch in getCallbacks(); newer versions use getTransactionItems(). */
    internal fun transactionItems(tx: Any): List<Any?> {
        var found = false
        for (name in arrayOf("getTransactionItems", "getCallbacks")) {
            val m = tx.javaClass.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.isEmpty() }
                ?: continue
            found = true
            m.isAccessible = true
            val list = m.invoke(tx) as? List<*>
            if (!list.isNullOrEmpty()) return list
        }
        if (!found) Log.e(TAG, "engine 2: unknown launch transaction, using engine 1")
        return emptyList()
    }

    /**
     * Many apps need their Application to exist before a screen object can even be constructed.
     * Android creates the Application right after the screen object, so do it one step earlier.
     */
    @JvmStatic
    fun beforeNewActivity(intent: Intent?) {
        val pkg = intent?.component?.packageName ?: return
        val vine = appFor(pkg) ?: return
        if (vine.guest.application != null) return
        val store = VineStore(VineHost.app)
        try {
            val at = Class.forName("android.app.ActivityThread")
            val thread = at.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
            val compatClass = Class.forName("android.content.res.CompatibilityInfo")
            val compat = compatClass.getDeclaredField("DEFAULT_COMPATIBILITY_INFO").apply { isAccessible = true }.get(null)
            // The CompatibilityInfo argument exists on some Android versions only
            val getInfo = at.declaredMethods.first { it.name == "getPackageInfoNoCheck" }.apply { isAccessible = true }
            val getArgs = getInfo.parameterTypes.map { if (it == ApplicationInfo::class.java) infoFor(vine) else compat }
            val loadedApk = getInfo.invoke(thread, *getArgs.toTypedArray())!!
            val instrumentation = at.getDeclaredMethod("getInstrumentation").apply { isAccessible = true }.invoke(thread)
            forgetHostNetworkRules(store, vine)
            loadedApk.javaClass.getDeclaredMethod(
                "makeApplication", Boolean::class.javaPrimitiveType, Instrumentation::class.java,
            ).apply { isAccessible = true }.invoke(loadedApk, false, instrumentation)
            vine.application?.let { VineLaunch.makeInitialApplication(vine) }
            VineHost.logStep(store, vine.clone, ProbeStep(ProbeId.APP, true, "engine 2 onCreate ok"))
            runCatching { VineStartNotes.write(store, vine, later = true) }
        } catch (t: Throwable) {
            val cause = if (t is InvocationTargetException && t.cause != null) t.cause!! else t
            VineHost.logStep(store, vine.clone, ProbeStep(ProbeId.APP, false, cause.brief()))
            runCatching { VineStartNotes.write(store, vine) }
            throw RuntimeException("clone app failed to start (engine 2)", cause)
        }
    }

    /**
     * This process already holds the Phone app's network rules. Android will not merge them with
     * an app that has per-domain rules of its own (Instagram) and fails to start it, so they are
     * dropped first and the clone's rules become the process's rules, as for an installed app.
     */
    private fun forgetHostNetworkRules(store: VineStore, vine: VineApp) {
        try {
            val config = Class.forName("android.security.net.config.ApplicationConfig")
            config.getDeclaredMethod("setDefaultInstance", config).apply { isAccessible = true }
                .invoke(null, *arrayOf<Any?>(null))
        } catch (t: Throwable) {
            VineReports.append(store, vine.clone.id, "swallowed.txt", "network rules not reset:\n" + t.brief(6))
        }
    }

    /**
     * Android's own code names the caller when it asks the system for something (a broadcast
     * receiver, a service). Here that must be the Phone app, which owns this process, or the
     * request is refused. getPackageName() still answers with the clone's name.
     */
    fun useHostCallerName(vine: VineApp, ctx: Context) {
        try {
            val real = realBase(ctx)
            real.javaClass.getDeclaredField("mBasePackageName").apply { isAccessible = true }
                .set(real, VineLaunch.hostPkg)
        } catch (t: Throwable) {
            VineReports.append(VineStore(VineHost.app), vine.clone.id, "swallowed.txt", "caller name not set: " + t.brief(3))
        }
    }

    /** Runs just before the clone's Application.onCreate: wraps its context and starts its providers. */
    @JvmStatic
    fun beforeApplicationCreate(app: Application) {
        val vine = appFor(app.packageName) ?: return
        val g = vine.guest
        if (g.application != null) return
        g.application = app
        g.loader = app.classLoader
        addApacheHttp(vine, app.classLoader)
        val real = app.baseContext
        g.resources = real.resources
        useHostCallerName(vine, real)
        runCatching { VineScreenTrace.install(vine.clone.id, app) }
        try {
            val field = ContextWrapper::class.java.getDeclaredField("mBase").apply { isAccessible = true }
            field.set(app, VineContext(real, g, real.resources, g.pkg.startsWith("com.instagram.")))
        } catch (t: Throwable) {
            Log.w(TAG, "application context not wrapped", t)
        }
        installProviders(vine, app)
    }

    /**
     * The class loader Android built here can lack the old Apache HTTP classes, and Instagram
     * aborts in native code on its first request without them. Add the jar to it directly.
     */
    private fun addApacheHttp(vine: VineApp, loader: ClassLoader) {
        val probe = "org.apache.http.entity.InputStreamEntity"
        fun found() = runCatching { Class.forName(probe, false, loader) }.isSuccess
        val before = found()
        var problem = ""
        if (!before) {
            try {
                Class.forName("dalvik.system.BaseDexClassLoader")
                    .getDeclaredMethod("addDexPath", String::class.java)
                    .apply { isAccessible = true }
                    .invoke(loader, "/system/framework/org.apache.http.legacy.jar")
            } catch (t: Throwable) {
                problem = " " + t.brief(4)
            }
        }
        VineReports.append(
            VineStore(VineHost.app), vine.clone.id, "boot.txt",
            "apache http: before=$before after=${found()}$problem",
        )
    }

    /** Providers are installed through Android's own routine, so the clone's own lookups find them locally. */
    private fun installProviders(vine: VineApp, app: Application) {
        val store = VineStore(VineHost.app)
        try {
            val e2 = infoFor(vine)
            val at = Class.forName("android.app.ActivityThread")
            val thread = at.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
            val install = at.getDeclaredMethod("installContentProviders", Context::class.java, List::class.java)
                .apply { isAccessible = true }
            for (p in vine.providers.filter { it.enabled }.sortedByDescending { it.initOrder }) {
                try {
                    val copy = ProviderInfo(p).apply { applicationInfo = e2 }
                    install.invoke(thread, app, listOf(copy))
                } catch (t: Throwable) {
                    val cause = if (t is InvocationTargetException && t.cause != null) t.cause!! else t
                    VineReports.append(store, vine.clone.id, "swallowed.txt", "provider " + p.name + " failed:\n" + cause.brief(6))
                }
            }
        } catch (t: Throwable) {
            VineReports.append(store, vine.clone.id, "swallowed.txt", "providers not installed:\n" + t.brief(6))
        }
    }
}

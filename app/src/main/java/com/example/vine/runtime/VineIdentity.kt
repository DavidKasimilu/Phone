package com.example.vine.runtime

import android.app.ActivityManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import android.os.Process
import android.util.Log
import com.example.vine.VineStore
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * Lets a clone ask Android about itself and get answers about the clone, not about the Phone app
 * or the installed original. Lives in the clone's own process only. Every part may fail on its
 * own: a failure is logged and the clone carries on without that part.
 */
object VineIdentity {
    private var installed = false

    @Synchronized
    fun install(app: VineApp) {
        if (installed || VineHost.slot < 0) return
        installed = true
        step(app, "package manager") { packageManager(app) }
        step(app, "activity manager") { activityManager(app) }
    }

    /** The clone's own content:// calls then stay in this process. */
    fun registerProvider(app: VineApp, provider: ContentProvider, info: ProviderInfo) {
        if (info.authority.isNullOrEmpty()) return
        step(app, "provider " + info.authority) {
            val transport = ContentProvider::class.java.getDeclaredMethod("getIContentProvider")
                .apply { isAccessible = true }.invoke(provider)
            val holderClass = Class.forName("android.app.ContentProviderHolder")
            val holder = holderClass.getDeclaredConstructor(ProviderInfo::class.java)
                .apply { isAccessible = true }.newInstance(info)
            holderClass.getDeclaredField("provider").apply { isAccessible = true }.set(holder, transport)
            holderClass.getDeclaredField("noReleaseNeeded").apply { isAccessible = true }.setBoolean(holder, true)
            val at = Class.forName("android.app.ActivityThread")
            val thread = at.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
            at.declaredMethods.first { it.name == "installProvider" && it.parameterTypes.size == 6 }
                .apply { isAccessible = true }
                .invoke(thread, app.context, holder, info, false, true, true)
        }
    }

    private fun step(app: VineApp, what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Log.w("Vine", "identity: $what failed", t)
            VineReports.append(VineStore(VineHost.app), app.clone.id, "swallowed.txt", "identity: $what failed:\n" + t.brief(5))
        }
    }

    private fun forward(real: Any, m: Method, args: Array<Any?>): Any? = try {
        m.invoke(real, *args)
    } catch (e: InvocationTargetException) {
        throw e.cause ?: e
    }

    private fun ownInfo(app: VineApp): PackageInfo? {
        @Suppress("DEPRECATION")
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or PackageManager.GET_META_DATA or PackageManager.GET_PERMISSIONS
        @Suppress("DEPRECATION")
        val signed = PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES
        val pm = VineHost.app.packageManager
        // Reading signatures out of an APK file hashes all of it, which froze big apps on the main
        // thread. Android has already checked the installed app, so take its certificates.
        val installed = runCatching { pm.getPackageInfo(app.guest.pkg, signed) }.getOrNull()
        @Suppress("DEPRECATION")
        val usable = installed?.signatures?.isNotEmpty() == true
        val pi = pm.getPackageArchiveInfo(app.apks[0].path, if (usable) flags else flags or signed) ?: return null
        if (usable) {
            @Suppress("DEPRECATION")
            pi.signatures = installed!!.signatures
            if (android.os.Build.VERSION.SDK_INT >= 28) pi.signingInfo = installed!!.signingInfo
        }
        pi.applicationInfo = app.info
        pi.firstInstallTime = app.clone.createdAt
        pi.lastUpdateTime = app.clone.createdAt
        pi.activities?.forEach { it.applicationInfo = app.info }
        pi.services?.forEach { it.applicationInfo = app.info }
        pi.receivers?.forEach { it.applicationInfo = app.info }
        pi.providers?.forEach { it.applicationInfo = app.info }
        return pi
    }

    private fun packageManager(app: VineApp) {
        val pkg = app.guest.pkg
        val own = ownInfo(app) ?: error("clone apk could not be parsed")
        // Answers cached before this point would hide the new ones
        for (name in arrayOf("disableApplicationInfoCache", "disablePackageInfoCache")) {
            runCatching { PackageManager::class.java.getDeclaredMethod(name).apply { isAccessible = true }.invoke(null) }
        }
        val at = Class.forName("android.app.ActivityThread")
        val real = at.getDeclaredMethod("getPackageManager").apply { isAccessible = true }.invoke(null)!!
        val iface = Class.forName("android.content.pm.IPackageManager")
        val proxy = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface), InvocationHandler { _, m, a ->
            val args: Array<Any?> = a ?: emptyArray()
            val first = args.firstOrNull()
            val mine = first == pkg
            val part = (first as? ComponentName)?.takeIf { it.packageName == pkg }?.className
            val answer: Any? = when (m.name) {
                "getPackageInfo" -> if (mine) own else null
                "getApplicationInfo" -> if (mine) app.info else null
                "getPackageUid" -> if (mine) Process.myUid() else null
                "getActivityInfo" -> own.activities?.firstOrNull { it.name == part }?.let { ActivityInfo(it) }
                "getReceiverInfo" -> own.receivers?.firstOrNull { it.name == part }?.let { ActivityInfo(it) }
                "getServiceInfo" -> own.services?.firstOrNull { it.name == part }?.let { ServiceInfo(it) }
                "getProviderInfo" -> own.providers?.firstOrNull { it.name == part }?.let { ProviderInfo(it) }
                "resolveContentProvider" ->
                    own.providers?.firstOrNull { p -> first in p.authority.orEmpty().split(';') }?.let { ProviderInfo(it) }
                else -> null
            }
            answer ?: forward(real, m, args)
        })
        at.getDeclaredField("sPackageManager").apply { isAccessible = true }.set(null, proxy)
        Class.forName("android.app.ApplicationPackageManager").getDeclaredField("mPM")
            .apply { isAccessible = true }.set(VineHost.app.packageManager, proxy)
    }

    /** A broadcast the clone sends to "its own package" has to be addressed to this process. */
    private fun activityManager(app: VineApp) {
        val pkg = app.guest.pkg
        val host = (app.context.baseContext as Context).packageName
        val singleton = Class.forName("android.app.ActivityManager").getDeclaredField("IActivityManagerSingleton")
            .apply { isAccessible = true }.get(null)!!
        val type = Class.forName("android.util.Singleton")
        type.getDeclaredMethod("get").apply { isAccessible = true }.invoke(singleton)
        val field = type.getDeclaredField("mInstance").apply { isAccessible = true }
        val real = field.get(singleton)!!
        val iface = Class.forName("android.app.IActivityManager")
        val proxy = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface), InvocationHandler { _, m, a ->
            val args: Array<Any?> = a ?: emptyArray()
            if (m.name.startsWith("broadcastIntent")) {
                for (i in args.indices) {
                    val intent = args[i] as? Intent ?: continue
                    if (intent.getPackage() == pkg) args[i] = Intent(intent).setPackage(host)
                }
            }
            val answer = try {
                forward(real, m, args)
            } catch (e: SecurityException) {
                // Asked under the clone's name: ask again as the Phone app. Never for calls that
                // stop apps, which would then stop the Phone app itself.
                val stops = m.name.startsWith("forceStop") || m.name.startsWith("kill")
                if (stops || args.none { it == pkg }) throw e
                forward(real, m, args.map { if (it == pkg) host else it }.toTypedArray())
            }
            // Android lists this process under the Phone app's name. An app that reads that takes
            // itself for one of its side processes and skips its main setup.
            if (m.name == "getRunningAppProcesses") {
                (answer as? List<*>)?.forEach {
                    val p = it as? ActivityManager.RunningAppProcessInfo ?: return@forEach
                    if (p.pid == Process.myPid()) {
                        p.processName = pkg
                        p.pkgList = arrayOf(pkg)
                    }
                }
            }
            answer
        })
        field.set(singleton, proxy)
    }
}

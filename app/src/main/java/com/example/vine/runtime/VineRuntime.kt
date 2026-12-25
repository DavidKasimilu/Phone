package com.example.vine.runtime

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import android.content.res.AssetManager
import android.content.res.Resources
import android.os.Process
import android.util.Log
import com.example.vine.VineClone
import com.example.vine.VineSettings
import com.example.vine.VineStore
import dalvik.system.PathClassLoader
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File
import java.util.zip.ZipFile

object VineRuntime {
    private const val TAG = "Vine"
    private var bypassed = false
    private val loaded = HashMap<String, VineApp>()

    @Synchronized fun get(cloneId: String): VineApp? = loaded[cloneId]

    @Synchronized fun findByLoader(cl: ClassLoader?): VineApp? =
        if (cl == null) null else loaded.values.firstOrNull { it.loader === cl }

    @Synchronized fun unload(cloneId: String) {
        loaded.remove(cloneId)
    }

    @Synchronized
    fun ensureHiddenApis(): String {
        if (!bypassed) {
            check(HiddenApiBypass.addHiddenApiExemptions("L")) { "bypass refused" }
            bypassed = true
        }
        return "API ${android.os.Build.VERSION.SDK_INT}"
    }

    private fun <T> stage(log: (ProbeStep) -> Unit, id: ProbeId, block: () -> Pair<T, String>): T {
        try {
            val (value, detail) = block()
            Log.i(TAG, "$id ok $detail")
            log(ProbeStep(id, true, detail))
            return value
        } catch (t: Throwable) {
            Log.e(TAG, "$id failed", t)
            log(ProbeStep(id, false, t.brief()))
            throw t
        }
    }

    private class Parsed(
        val ai: ApplicationInfo,
        val activities: Map<String, ActivityInfo>,
        val providers: List<ProviderInfo>,
        val services: Map<String, ServiceInfo>,
    )

    fun load(
        ctx: Context,
        store: VineStore,
        clone: VineClone,
        fresh: Boolean = false,
        log: (ProbeStep) -> Unit = {},
    ): VineApp {
        synchronized(this) {
            loaded[clone.id]?.let { cached ->
                if (!fresh || cached.application != null) {
                    ProbeId.values().filter { it != ProbeId.APP }.forEach { log(ProbeStep(it, true, "cached")) }
                    return cached
                }
            }
        }

        val host = ctx.applicationContext
        val pm = host.packageManager

        stage(log, ProbeId.BYPASS) { Unit to ensureHiddenApis() }

        val apks = (store.apkDir(clone.id).listFiles { f -> f.extension == "apk" } ?: emptyArray())
            .sortedWith(compareBy({ it.name != "base.apk" }, { it.name }))
        check(apks.isNotEmpty()) { "clone apk missing" }

        val nat = stage(log, ProbeId.LIBS) {
            val r = VineNative.prepare(store, clone, apks)
            if (r.abi == null && r.needed.isNotEmpty()) {
                val proc = if (Process.is64Bit()) "64-bit" else "32-bit"
                error("app ships ${r.needed.joinToString()} but Vine runs $proc")
            }
            r to (if (r.abi == null) "none needed" else "${r.abi} x${r.count}")
        }

        val sandbox = store.dataDir(clone.id)
        val extDir = File(store.cloneDir(clone.id), "ext").apply { mkdirs() }

        val parsed = stage(log, ProbeId.MANIFEST) {
            val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_META_DATA
            @Suppress("DEPRECATION")
            val pi = pm.getPackageArchiveInfo(apks[0].path, flags)
            @Suppress("DEPRECATION")
            val base = pi?.applicationInfo ?: pm.getApplicationInfo(clone.pkg, 0)
            val ai = ApplicationInfo(base).apply {
                packageName = clone.pkg
                sourceDir = apks[0].path
                publicSourceDir = apks[0].path
                val splits = apks.drop(1).map { it.path }.toTypedArray()
                splitSourceDirs = if (splits.isEmpty()) null else splits
                splitPublicSourceDirs = splitSourceDirs
                nativeLibraryDir = nat.dir.path
                this.dataDir = sandbox.path
                uid = Process.myUid()
                if (VineSettings.load(store, clone.id).engine2) {
                    sharedLibraryFiles = sharedLibraries(pm, clone.pkg) ?: base.sharedLibraryFiles
                }
                // Android took the old Apache HTTP classes out of its core. An app that still uses
                // them asks for this jar in its manifest, which reading the apk alone does not
                // act on, so every clone gets it (Instagram aborts on its first request without).
                val apache = "/system/framework/org.apache.http.legacy.jar"
                val libs = sharedLibraryFiles.orEmpty()
                if (apache !in libs && File(apache).exists()) sharedLibraryFiles = arrayOf(*libs, apache)
            }
            val acts = pi?.activities?.onEach { it.applicationInfo = ai }?.associateBy { it.name } ?: emptyMap()
            val provs = pi?.providers?.onEach { it.applicationInfo = ai }?.toList() ?: emptyList()
            val svcs = pi?.services?.onEach { it.applicationInfo = ai }?.associateBy { it.name } ?: emptyMap()
            val detail = if (pi != null) {
                "${acts.size}a ${svcs.size}s ${pi.receivers?.size ?: 0}r ${provs.size}p"
            } else "installed info"
            Parsed(ai, acts, provs, svcs) to detail
        }
        val info = parsed.ai

        var launcher: String? = null
        val loader = stage(log, ProbeId.CLASSES) {
            val withDex = apks.filter { hasDex(it) }
            check(withDex.isNotEmpty()) { "no dex code" }
            val parent = host.classLoader.parent ?: ClassLoader.getSystemClassLoader()
            val lib = if (nat.abi != null) nat.dir.path else null
            // uses-library jars (org.apache.http.legacy, maps ...) sit outside the apk
            val code = withDex.map { it.path } + info.sharedLibraryFiles.orEmpty().filter { File(it).canRead() }
            val cl = PathClassLoader(code.joinToString(":"), lib, parent)
            val appCls = info.className ?: "android.app.Application"
            Class.forName(appCls, false, cl)
            // The launcher is often an <activity-alias>; load the real screen it points to
            val rawLauncher = VineManifest.launcher(apks[0], clone.pkg)
                ?: pm.getLaunchIntentForPackage(clone.pkg)?.component?.className
            launcher = rawLauncher?.let { parsed.activities[it]?.targetActivity ?: it }
            // Some apps (Facebook and Instagram Lite) load their screens from extra code files only
            // after they have started, so a launcher class that is not there yet is not an error.
            var late = false
            launcher?.let {
                try {
                    Class.forName(it, false, cl)
                } catch (_: ClassNotFoundException) {
                    late = true
                }
            }
            val tag = if (launcher == null) "" else if (late) " + launcher (late)" else " + launcher"
            cl to (appCls.substringAfterLast('.') + tag)
        }

        val res = stage(log, ProbeId.RESOURCES) {
            val r = buildResources(host, pm, info, apks)
            val label = if (info.labelRes != 0) r.getString(info.labelRes) else clone.label
            r to (label + " | " + assetNames(r))
        }

        val guest = VineGuest(clone.id, clone.pkg, info, loader, res, sandbox, extDir, apks.map { it.path })
        val context = VineContext(host, guest)
        val app = VineApp(clone, info, loader, res, guest, context, nat.abi, apks, parsed.activities, parsed.providers, parsed.services, launcher)
        synchronized(this) { loaded[clone.id] = app }
        return app
    }

    /** Only the installed app's record lists these; an archive parse does not. */
    private fun sharedLibraries(pm: PackageManager, pkg: String): Array<String>? = try {
        @Suppress("DEPRECATION")
        pm.getApplicationInfo(pkg, PackageManager.GET_SHARED_LIBRARY_FILES).sharedLibraryFiles
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    private fun assetNames(r: Resources): String = try {
        val m = AssetManager::class.java.getDeclaredMethod("getApkAssets").apply { isAccessible = true }
        val list = (m.invoke(r.assets) as Array<*>).mapNotNull { a ->
            a?.javaClass?.getDeclaredMethod("getDebugName")?.apply { isAccessible = true }
                ?.invoke(a)?.toString()?.substringAfterLast('/')
        }
        list.size.toString() + " assets: " + list.joinToString(",").take(160)
    } catch (t: Throwable) {
        "assets ?"
    }

    private fun hasDex(apk: File): Boolean = ZipFile(apk).use { it.getEntry("classes.dex") != null }

    private fun buildResources(host: Context, pm: PackageManager, info: ApplicationInfo, apks: List<File>): Resources {
        try {
            return pm.getResourcesForApplication(info)
        } catch (t: Throwable) {
            Log.w(TAG, "getResourcesForApplication failed, using AssetManager", t)
        }
        val am = AssetManager::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        val add = AssetManager::class.java.getDeclaredMethod("addAssetPath", String::class.java)
        add.isAccessible = true
        apks.forEach { add.invoke(am, it.path) }
        @Suppress("DEPRECATION")
        return Resources(am, host.resources.displayMetrics, host.resources.configuration)
    }
}

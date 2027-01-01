package com.example.vine.runtime

import android.app.Application
import android.content.Context
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.view.Display
import android.view.LayoutInflater
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** Everything that identifies one loaded clone. Shared by all VineContext copies of that clone. */
class VineGuest(
    val cloneId: String,
    val pkg: String,
    val info: ApplicationInfo,
    @Volatile var loader: ClassLoader,
    @Volatile var resources: Resources,
    val dataDir: File,
    val extDir: File,
    val apks: List<String> = emptyList(),
) {
    @Volatile var application: Application? = null
    val prefs = HashMap<String, SharedPreferences>()
}

/**
 * The Context a cloned app sees. Resources, class loader, package name and every private
 * folder come from the clone. Everything else (system services, content resolver ...) still
 * goes through the Phone app. Later phases take over more of that.
 */
class VineContext(
    base: Context,
    private val g: VineGuest,
    private val res: Resources = g.resources,
    // True where Android's own inflater must be used, see getSystemService
    private val androidInflater: Boolean = false,
) : ContextWrapper(base) {

    val cloneId: String get() = g.cloneId

    private var themeRes = 0
    private var cachedTheme: Resources.Theme? = null
    private val inflater: LayoutInflater by lazy { LayoutInflater.from(baseContext).cloneInContext(this) }

    // ---- identity, code, resources ---------------------------------------------------------
    /**
     * The clone's own code sees the clone's package name. Android's own classes (notifications,
     * windows, permissions ...) must see the Phone app's real name, or the system refuses the
     * call because that name does not match this process's identity.
     */
    override fun getPackageName(): String = if (askedByFramework()) baseContext.packageName else g.pkg

    private fun askedByFramework(): Boolean {
        for (f in Throwable().stackTrace) {
            when (f.className) {
                "com.example.vine.runtime.VineContext",
                "android.content.ContextWrapper",
                "android.view.ContextThemeWrapper",
                "android.app.Activity",
                "android.app.Service",
                "android.app.Application" -> continue
                // Building an Intent(context, Class) asks on behalf of the clone's own code
                "android.content.ComponentName",
                "android.content.Intent" -> return false
            }
            val c = f.className
            return c.startsWith("android.") || c.startsWith("com.android.") ||
                c.startsWith("java.") || c.startsWith("dalvik.") || c.startsWith("libcore.")
        }
        return false
    }
    override fun getApplicationInfo(): ApplicationInfo = g.info
    override fun getPackageCodePath(): String = g.info.sourceDir
    override fun getPackageResourcePath(): String = g.info.sourceDir
    override fun getClassLoader(): ClassLoader = g.loader
    override fun getResources(): Resources = res
    override fun getAssets() = res.assets
    override fun getApplicationContext(): Context = g.application ?: this

    @Synchronized
    override fun getTheme(): Resources.Theme {
        cachedTheme?.let { return it }
        val t = res.newTheme()
        val id = when {
            themeRes != 0 -> themeRes
            g.info.theme != 0 -> g.info.theme
            else -> android.R.style.Theme_DeviceDefault
        }
        t.applyStyle(id, true)
        cachedTheme = t
        return t
    }

    @Synchronized
    override fun setTheme(resid: Int) {
        themeRes = resid
        cachedTheme = null
    }

    override fun getSystemService(name: String): Any? {
        // Android's inflater reads resources through the Application or screen itself. Instagram
        // needs that: it stores layouts in a form only its own Resources class can open.
        if (name == Context.LAYOUT_INFLATER_SERVICE && !androidInflater) return inflater
        val service = super.getSystemService(name)
        if (name == Context.JOB_SCHEDULER_SERVICE && service != null) {
            VineSystemHooks.guardJobScheduler(service, g.pkg)
        }
        return service
    }

    override fun createConfigurationContext(overrideConfiguration: Configuration): Context {
        val cfg = Configuration(res.configuration).apply { updateFrom(overrideConfiguration) }
        // A private AssetManager: changing the configuration must not alter the clone's main resources
        val r = try {
            val am = AssetManager::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            val add = AssetManager::class.java.getDeclaredMethod("addAssetPath", String::class.java)
                .apply { isAccessible = true }
            g.apks.forEach { add.invoke(am, it) }
            @Suppress("DEPRECATION")
            Resources(am, res.displayMetrics, cfg)
        } catch (t: Throwable) {
            @Suppress("DEPRECATION")
            Resources(res.assets, res.displayMetrics, cfg)
        }
        return VineContext(baseContext, g, r)
    }

    override fun createDisplayContext(display: Display): Context =
        VineContext(baseContext.createDisplayContext(display), g, res)

    override fun createPackageContext(packageName: String?, flags: Int): Context =
        if (packageName == g.pkg) this else super.createPackageContext(packageName, flags)

    // Without these two the new context would read the Phone app's resources and folders
    override fun createAttributionContext(attributionTag: String?): Context =
        if (Build.VERSION.SDK_INT >= 30) {
            VineContext(baseContext.createAttributionContext(attributionTag), g, res)
        } else {
            this
        }

    // All of the clone's split apks are already loaded
    override fun createContextForSplit(splitName: String?): Context = this

    override fun createDeviceProtectedStorageContext(): Context = this
    override fun isDeviceProtectedStorage(): Boolean = false

    // ---- services of this clone run inside the clone process ---------------------------------
    private fun svcTarget(i: Intent): Pair<VineApp, String>? {
        val app = VineRuntime.get(g.cloneId) ?: return null
        val c = i.component ?: return null
        if (c.packageName != g.pkg || app.serviceInfo(c.className) == null) return null
        return app to c.className
    }

    override fun startService(service: Intent): ComponentName? {
        val t = svcTarget(service) ?: return super.startService(service)
        return VineServices.start(t.first, t.second, service)
    }

    override fun startForegroundService(service: Intent): ComponentName? {
        val t = svcTarget(service) ?: return super.startForegroundService(service)
        return VineServices.start(t.first, t.second, service)
    }

    override fun stopService(name: Intent): Boolean {
        val t = svcTarget(name) ?: return super.stopService(name)
        return VineServices.stop(t.first, t.second)
    }

    override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean {
        val t = svcTarget(service) ?: return super.bindService(service, conn, flags)
        return VineServices.bind(t.first, t.second, service, conn)
    }

    override fun unbindService(conn: ServiceConnection) {
        if (!VineServices.unbind(conn)) super.unbindService(conn)
    }

    // ---- private folders (all inside the clone's sandbox) -----------------------------------
    private fun dir(name: String) = File(g.dataDir, name).apply { mkdirs() }

    override fun getDataDir(): File = g.dataDir.apply { mkdirs() }
    override fun getFilesDir(): File = dir("files")
    override fun getNoBackupFilesDir(): File = dir("no_backup")
    override fun getCacheDir(): File = dir("cache")
    override fun getCodeCacheDir(): File = dir("code_cache")
    override fun getDir(name: String, mode: Int): File = dir("app_$name")

    override fun getExternalFilesDir(type: String?): File? =
        File(g.extDir, "files" + (type?.let { "/$it" } ?: "")).apply { mkdirs() }
    override fun getExternalFilesDirs(type: String?): Array<File> = arrayOf(getExternalFilesDir(type)!!)
    override fun getExternalCacheDir(): File? = File(g.extDir, "cache").apply { mkdirs() }
    override fun getExternalCacheDirs(): Array<File> = arrayOf(getExternalCacheDir()!!)
    override fun getObbDir(): File = File(g.extDir, "obb").apply { mkdirs() }
    override fun getObbDirs(): Array<File> = arrayOf(getObbDir())

    override fun getFileStreamPath(name: String): File = File(filesDir, name)
    override fun openFileInput(name: String): FileInputStream = FileInputStream(getFileStreamPath(name))
    override fun openFileOutput(name: String, mode: Int): FileOutputStream =
        FileOutputStream(getFileStreamPath(name), (mode and MODE_APPEND) != 0)
    override fun deleteFile(name: String): Boolean = getFileStreamPath(name).delete()
    override fun fileList(): Array<String> = filesDir.list() ?: emptyArray()

    // ---- databases --------------------------------------------------------------------------
    override fun getDatabasePath(name: String): File =
        if (name.startsWith("/")) File(name) else File(dir("databases"), name)

    override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?): SQLiteDatabase =
        openOrCreateDatabase(name, mode, factory, null)

    override fun openOrCreateDatabase(
        name: String,
        mode: Int,
        factory: SQLiteDatabase.CursorFactory?,
        errorHandler: DatabaseErrorHandler?,
    ): SQLiteDatabase {
        val f = getDatabasePath(name)
        f.parentFile?.mkdirs()
        var flags = SQLiteDatabase.CREATE_IF_NECESSARY
        if ((mode and MODE_ENABLE_WRITE_AHEAD_LOGGING) != 0) flags = flags or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING
        return SQLiteDatabase.openDatabase(f.path, factory, flags, errorHandler)
    }

    override fun deleteDatabase(name: String): Boolean = SQLiteDatabase.deleteDatabase(getDatabasePath(name))
    override fun databaseList(): Array<String> = dir("databases").list() ?: emptyArray()

    // ---- shared preferences -----------------------------------------------------------------
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences {
        val n = name ?: "null"
        synchronized(g.prefs) {
            return g.prefs.getOrPut(n) {
                try {
                    val c = Class.forName("android.app.SharedPreferencesImpl")
                    val ctor = c.getDeclaredConstructor(File::class.java, Int::class.javaPrimitiveType)
                    ctor.isAccessible = true
                    ctor.newInstance(File(dir("shared_prefs"), "$n.xml"), mode) as SharedPreferences
                } catch (_: Throwable) {
                    // Fallback: still isolated per clone through a prefixed name in the Phone app's own prefs
                    baseContext.getSharedPreferences("vine_${g.dataDir.parentFile?.name}_$n", mode)
                }
            }
        }
    }

    override fun deleteSharedPreferences(name: String?): Boolean {
        val n = name ?: "null"
        synchronized(g.prefs) { g.prefs.remove(n) }
        val f = File(dir("shared_prefs"), "$n.xml")
        File(f.path + ".bak").delete()
        return f.delete()
    }
}

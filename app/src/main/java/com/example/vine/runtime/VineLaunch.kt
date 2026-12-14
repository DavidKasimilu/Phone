package com.example.vine.runtime

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import android.view.ContextThemeWrapper
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * How a clone screen opens inside the Phone app:
 * 1. Vine asks Android to open VineStubActivity (carrying clone id + target screen).
 * 2. VineInstrumentation sees that and creates the clone's real Activity instead (createGuestActivity).
 * 3. Just before its onCreate, prepare() points the Activity at the clone's Context, resources and theme.
 * 4. Any startActivity the clone makes to its own screens is sent through the same path (rewrite).
 */
object VineLaunch {
    private const val TAG = "Vine"
    private const val STUB = "com.example.vine.VineStubActivity"
    private const val X_CLONE = "vine.clone"
    private const val X_CLS = "vine.cls"
    private const val X_TOKEN = "vine.token"

    @Volatile var hostPkg: String = ""

    // Same process, so the real intent waits here instead of being squeezed through a Parcel
    private val pending = ConcurrentHashMap<Long, Intent>()
    private val seq = AtomicLong(1)

    fun stubIntent(cloneId: String, cls: String, inner: Intent): Intent {
        val token = seq.getAndIncrement()
        pending[token] = inner
        return Intent().setClassName(hostPkg, STUB)
            .putExtra(X_CLONE, cloneId)
            .putExtra(X_CLS, cls)
            .putExtra(X_TOKEN, token)
    }

    fun launcherIntent(app: VineApp): Intent? {
        val cls = app.launcherClass ?: return null
        val inner = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(app.guest.pkg, cls)
        return stubIntent(app.clone.id, cls, inner)
    }

    @JvmStatic
    fun createGuestActivity(intent: Intent?): Activity? {
        if (intent == null) return null
        val cloneId = intent.getStringExtra(X_CLONE) ?: return null
        val cls = intent.getStringExtra(X_CLS) ?: return null
        val app = VineRuntime.get(cloneId) ?: return null
        return try {
            app.loader.loadClass(cls).getDeclaredConstructor().apply { isAccessible = true }.newInstance() as Activity
        } catch (t: Throwable) {
            Log.e(TAG, "cannot create $cls", t)
            null
        }
    }

    @JvmStatic
    fun prepare(activity: Activity) {
        val app = VineRuntime.findByLoader(activity.javaClass.classLoader) ?: return
        if (activity.baseContext is VineContext) return
        try {
            if (app.application == null) app.createApplication()
            val g = app.guest
            val ai = app.activityInfo(activity.javaClass.name)

            val newBase = VineContext(activity.baseContext, g)
            setField(ContextWrapper::class.java, activity, "mBase", newBase)
            val tw = ContextThemeWrapper::class.java
            setField(tw, activity, "mResources", g.resources)
            setField(tw, activity, "mInflater", null)
            setField(tw, activity, "mTheme", null)
            setField(tw, activity, "mThemeResource", 0)
            setField(Activity::class.java, activity, "mApplication", app.application)
            if (ai != null) {
                setField(Activity::class.java, activity, "mActivityInfo", ai)
                setField(Activity::class.java, activity, "mComponent", ComponentName(g.pkg, ai.name))
            }

            val token = activity.intent?.getLongExtra(X_TOKEN, -1L) ?: -1L
            pending.remove(token)?.let {
                it.setExtrasClassLoader(app.loader)
                activity.intent = it
            }

            val theme = ai?.themeResource?.takeIf { it != 0 }
                ?: g.info.theme.takeIf { it != 0 }
                ?: android.R.style.Theme_DeviceDefault
            activity.setTheme(theme)

            if (ai != null && ai.labelRes != 0) {
                runCatching { activity.title = g.resources.getString(ai.labelRes) }
            }
            if (ai != null && ai.screenOrientation != -1) {
                runCatching { activity.requestedOrientation = ai.screenOrientation }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "prepare failed for ${activity.javaClass.name}", t)
        }
    }

    /** Sends a clone's startActivity to the stub when it targets one of the clone's own screens. */
    @JvmStatic
    fun rewrite(who: Context?, intent: Intent?): Intent? {
        if (intent == null) return null
        val comp = intent.component ?: return intent
        val app = guestOf(who) ?: return intent
        if (comp.packageName != app.guest.pkg) return intent
        if (app.activityInfo(comp.className) == null) return intent
        return stubIntent(app.clone.id, comp.className, Intent(intent)).apply {
            flags = intent.flags and Intent.FLAG_ACTIVITY_NO_ANIMATION
        }
    }

    private fun guestOf(who: Context?): VineApp? {
        var c: Context? = who
        var n = 0
        while (c != null && n++ < 8) {
            VineRuntime.findByLoader(c.javaClass.classLoader)?.let { return it }
            if (c is VineContext) return VineRuntime.get(c.cloneId)
            c = (c as? ContextWrapper)?.baseContext
        }
        return null
    }

    private fun setField(cls: Class<*>, target: Any, name: String, value: Any?) {
        try {
            cls.getDeclaredField(name).apply { isAccessible = true }.set(target, value)
        } catch (t: Throwable) {
            Log.w(TAG, "field $name not set", t)
        }
    }
}

package com.example.vine.runtime

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import com.example.vine.VineSettings
import com.example.vine.VineStore
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * How a clone screen opens inside the Phone app, now with one process per clone:
 * 1. The Phone app asks Android to open VineStub<slot>, which lives in process :v<slot>.
 * 2. In that process VineInstrumentation sees it and loads the clone and creates its real Activity.
 * 3. Just before onCreate, prepare() points the Activity at the clone's Context, resources, theme.
 * 4. The clone's own startActivity calls to its own screens go through the same path (rewrite).
 */
object VineLaunch {
    private const val TAG = "Vine"
    const val X_CLONE = "vine.clone"
    const val X_CLS = "vine.cls"
    const val X_TOKEN = "vine.token"

    @Volatile var hostPkg: String = ""

    // Kept after first use: a recreated screen or onNewIntent needs the real intent again
    private val pending: MutableMap<Long, Intent> = Collections.synchronizedMap(
        object : LinkedHashMap<Long, Intent>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Intent>?) = size > 128
        },
    )
    // Starts at the clock, so a token left over from a dead process cannot match a new intent
    private val seq = AtomicLong(System.currentTimeMillis())
    private val screens = ArrayList<WeakReference<Activity>>()

    private fun stubName(slot: Int) = "com.example.vine.VineStub$slot"

    /** Used by the Phone app process: open a clone's launcher screen in clone process [slot]. */
    fun processIntent(hostPackage: String, slot: Int, cloneId: String, ownTask: Boolean = false): Intent {
        val i = Intent().setClassName(hostPackage, stubName(slot)).putExtra(X_CLONE, cloneId).putExtra(X_CLS, "")
        // Own window only when asked for: the game then cannot take the Phone app's task down with it
        if (ownTask) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return i
    }

    /** The real intent behind a placeholder launch started inside this process. */
    fun pendingIntent(token: Long): Intent? = pending[token]

    /** Used inside a clone process: open another screen of the clone. */
    private fun stubIntent(stub: String, cloneId: String, cls: String, inner: Intent): Intent {
        val token = seq.getAndIncrement()
        pending[token] = inner
        return Intent().setClassName(hostPkg, stub)
            .putExtra(X_CLONE, cloneId).putExtra(X_CLS, cls).putExtra(X_TOKEN, token)
    }

    /** One line per launch milestone, so a process that dies or hangs still shows how far it got. */
    private fun boot(cloneId: String, msg: String) {
        try {
            VineReports.append(
                VineStore(VineHost.app), cloneId, "boot.txt",
                (System.currentTimeMillis() % 100000).toString() + " " + msg +
                    " slot=" + VineHost.slot + " pid=" + android.os.Process.myPid(),
            )
        } catch (_: Throwable) {
        }
    }

    fun ensureLoaded(cloneId: String): VineApp? {
        VineRuntime.get(cloneId)?.let { return it }
        VineHost.currentClone = cloneId
        val ctx = VineHost.app
        val store = VineStore(ctx)
        val clone = store.load().firstOrNull { it.id == cloneId } ?: return null
        VineHost.resetSteps()
        if (VineHost.slot >= 0) {
            VineHost.spoofProcessName(clone.pkg, clone.id)
            VineSystemHooks.installPackageManagerGuard(clone.pkg)
            VineBinder.install(clone.pkg, ctx.packageName)
        }
        return try {
            val app = VineRuntime.load(ctx, store, clone, fresh = false) { VineHost.logStep(store, clone, it) }
            app.beta = VineSettings.load(store, clone.id).engine2
            if (app.beta) VineIdentity.install(app)
            boot(cloneId, if (app.beta) "mode: bolt on" else "mode: plain")
            app
        } catch (t: Throwable) {
            null
        }
    }

    @JvmStatic
    fun createGuestActivity(intent: Intent?): Activity? {
        if (intent == null) return null
        val cloneId = intent.getStringExtra(X_CLONE) ?: return null
        VineHost.currentClone = cloneId
        boot(cloneId, "newActivity")
        val app = ensureLoaded(cloneId)
        boot(cloneId, if (app == null) "load failed" else "loaded")
        if (app != null) {
            boot(cloneId, "files " + app.apks.joinToString(" ") { it.name + ":" + it.length() / 1024 + "k" })
        }
        if (app == null) return null
        val raw = intent.getStringExtra(X_CLS)?.takeIf { it.isNotEmpty() } ?: app.launcherClass ?: return null
        val cls = app.activityInfo(raw)?.targetActivity ?: raw
        intent.component?.className?.let { VineStubs.remember(cls, it) }
        // Many apps need their Application ready before an Activity object can even be constructed
        boot(cloneId, "starting app")
        ensureApplication(app)
        boot(cloneId, "app started")
        return try {
            app.loader.loadClass(cls).getDeclaredConstructor().apply { isAccessible = true }.newInstance() as Activity
        } catch (t: Throwable) {
            Log.e(TAG, "cannot create $cls", t)
            VineReports.write(VineStore(VineHost.app), cloneId, "crash.txt", "cannot create $cls\n" + Log.getStackTraceString(t))
            null
        }
    }

    internal fun ensureApplication(app: VineApp) {
        if (app.application != null) return
        val store = VineStore(VineHost.app)
        try {
            app.createApplication()
            if (app.beta) makeInitialApplication(app)
            // Keeps "exit" and "go to background" from taking the Phone app along, and notes who asked
            app.application?.let { runCatching { VineScreenTrace.install(app.clone.id, it) } }
            VineHost.logStep(store, app.clone, ProbeStep(ProbeId.APP, true, "onCreate ok"))
            app.application?.let {
                VineResAdopt.scan(it, android.app.Application::class.java, app.guest.resources, VineHost.app.applicationInfo.sourceDir)
            }
        } catch (t: Throwable) {
            VineHost.logStep(store, app.clone, ProbeStep(ProbeId.APP, false, t.brief()))
            // Fail loudly: only this clone process stops, the Phone app is unaffected
            throw RuntimeException("clone app failed to start", t)
        }
    }

    /** Libraries that ask Android for "the current application" must get the clone's, not Vine's. */
    internal fun makeInitialApplication(app: VineApp) {
        try {
            val at = Class.forName("android.app.ActivityThread")
            val thread = at.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
            at.getDeclaredField("mInitialApplication").apply { isAccessible = true }.set(thread, app.application)
        } catch (t: Throwable) {
            Log.w(TAG, "initial application not set", t)
        }
    }

    @JvmStatic
    fun prepare(activity: Activity) {
        val app = VineRuntime.findByLoader(activity.javaClass.classLoader) ?: return
        if (activity.baseContext is VineContext) return
        synchronized(screens) {
            screens.removeAll { it.get() == null }
            screens.add(WeakReference(activity))
        }
        checkScreenLater(activity, app.clone.id)
        VineSwipeDown.attach(activity)
        if (app.engine2) {
            prepareEngine2(activity, app)
            return
        }

        ensureApplication(app)

        try {
            val g = app.guest
            val ai = app.activityInfo(activity.javaClass.name)

            // An app's wrapper made later from the screen's original Context would still read the
            // Phone app's files, so that Context is re-pointed too (Extra compatibility only)
            if (app.beta) {
                adoptBaseResources(activity.baseContext, g, app.apks[0].path)
                repointWhenCreated(activity, app)
            }

            val newBase = VineContext(activity.baseContext, g)
            setField(ContextWrapper::class.java, activity, "mBase", newBase)
            val tw = ContextThemeWrapper::class.java
            setField(tw, activity, "mResources", g.resources)
            // mInflater is deliberately kept: it is the one Android hooked to this screen when it
            // attached it. A fresh one loses that hook, and <fragment> / FragmentContainerView
            // layouts then crash. It reads resources and classes through the screen, so it follows the clone.
            setField(tw, activity, "mTheme", null)
            setField(tw, activity, "mThemeResource", 0)
            setField(Activity::class.java, activity, "mApplication", app.application)
            if (ai != null) {
                setField(Activity::class.java, activity, "mActivityInfo", ai)
                setField(Activity::class.java, activity, "mComponent", ComponentName(g.pkg, ai.name))
            }

            val token = activity.intent?.getLongExtra(X_TOKEN, -1L) ?: -1L
            val inner = pending[token]
                ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(g.pkg, activity.javaClass.name)
            inner.setExtrasClassLoader(app.loader)
            activity.intent = inner

            val theme = ai?.themeResource?.takeIf { it != 0 }
                ?: g.info.theme.takeIf { it != 0 }
                ?: android.R.style.Theme_DeviceDefault
            activity.setTheme(theme)
            if (app.beta && ai != null && ai.softInputMode != 0) activity.window.setSoftInputMode(ai.softInputMode)

            if (ai != null && ai.labelRes != 0) {
                runCatching { activity.title = g.resources.getString(ai.labelRes) }
            }
            if (ai != null && ai.screenOrientation != -1) {
                runCatching { activity.requestedOrientation = ai.screenOrientation }
            }
            adoptHostResources(activity, g)
            applySettings(activity, g.cloneId)
            applyTaskDescription(activity, app)
            // After onCreate, when the app has finished setting up its window
            Handler(Looper.getMainLooper()).post { paintBackdrop(activity) }
        } catch (t: Throwable) {
            Log.e(TAG, "prepare failed for ${activity.javaClass.name}", t)
        }
    }

    /**
     * A full screen with nothing solid behind its views is never cleared between frames, so old
     * frames stay on it and smear while scrolling. Puts the theme's background colour underneath.
     */
    private fun paintBackdrop(activity: Activity) {
        runCatching {
            if (activity.isFinishing || activity.isDestroyed) return
            val a = activity.obtainStyledAttributes(
                intArrayOf(
                    android.R.attr.windowIsTranslucent,
                    android.R.attr.windowIsFloating,
                    android.R.attr.colorBackground,
                ),
            )
            val seeThrough = a.getBoolean(0, false) || a.getBoolean(1, false)
            val colour = a.getColor(2, android.graphics.Color.BLACK) or 0xFF000000.toInt()
            a.recycle()
            if (seeThrough) return
            val current = activity.window.decorView.background
            if (current != null && current.opacity == android.graphics.PixelFormat.OPAQUE) return
            val solid = android.graphics.drawable.ColorDrawable(colour)
            activity.window.setBackgroundDrawable(
                if (current == null) solid else android.graphics.drawable.LayerDrawable(arrayOf(solid, current)),
            )
            boot(
                VineRuntime.findByLoader(activity.javaClass.classLoader)?.clone?.id ?: return,
                "solid background added to ${activity.javaClass.name}",
            )
        }
    }

    /** Engine 2: Android already built the screen properly; only add Vine's context wrapper and settings. */
    private fun prepareEngine2(activity: Activity, app: VineApp) {
        try {
            val g = app.guest
            val real = activity.baseContext
            VineEngine2.useHostCallerName(app, real)
            val context = VineContext(real, g, real.resources, g.pkg.startsWith("com.instagram."))
            setField(ContextWrapper::class.java, activity, "mBase", context)
            val ai = app.activityInfo(activity.javaClass.name)
            if (ai != null && ai.screenOrientation != -1) {
                runCatching { activity.requestedOrientation = ai.screenOrientation }
            }
            applySettings(activity, g.cloneId)
            applyTaskDescription(activity, app)
        } catch (t: Throwable) {
            Log.e(TAG, "engine 2 prepare failed", t)
        }
    }

    /** Per-clone choices made in Vine: screen direction, fullscreen, keep screen on. */
    private fun applySettings(activity: Activity, cloneId: String) {
        try {
            val s = VineSettings.load(VineStore(VineHost.app), cloneId)
            when (s.orientation) {
                1 -> activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                2 -> activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            if (s.keepAwake) activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (s.fullscreen && android.os.Build.VERSION.SDK_INT >= 30) {
                // After the clone has set up its screen, so it cannot interfere with window setup
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    activity.window.insetsController?.let {
                        it.hide(android.view.WindowInsets.Type.systemBars())
                        it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "settings not applied", t)
        }
    }

    /** Recents shows the game's own name and icon instead of the Phone app's. */
    private fun applyTaskDescription(activity: Activity, app: VineApp) {
        try {
            val icon = android.graphics.BitmapFactory.decodeFile(VineStore(VineHost.app).iconFile(app.clone.id).path)
            @Suppress("DEPRECATION")
            activity.setTaskDescription(android.app.ActivityManager.TaskDescription(app.clone.label, icon))
        } catch (t: Throwable) {
            Log.w(TAG, "task description not set", t)
        }
    }

    private fun adoptBaseResources(base: Context, g: VineGuest, guestApk: String) {
        try {
            var c: Context? = base
            var fixed = 0
            while (c != null) {
                if (VineResAdopt.adoptForeign(c.resources, g.resources, guestApk)) fixed++
                c = (c as? ContextWrapper)?.baseContext
            }
            boot(g.cloneId, "base resources re-pointed: $fixed")
        } catch (t: Throwable) {
            Log.w(TAG, "adoptBaseResources failed", t)
        }
    }

    private fun adoptHostResources(activity: Activity, g: VineGuest) {
        try {
            val hostApk = VineHost.app.applicationInfo.sourceDir
            var fixed = VineResAdopt.scan(activity, Activity::class.java, g.resources, hostApk)
            if (VineResAdopt.adopt(activity.resources, g.resources, hostApk)) fixed++
            if (VineResAdopt.adopt(activity.layoutInflater.context.resources, g.resources, hostApk)) fixed++
            fixed += VineResAdopt.adoptWrappers(g.loader, g.resources, hostApk)
            if (fixed > 0) {
                VineReports.append(
                    VineStore(VineHost.app), g.cloneId, "swallowed.txt",
                    "diag: re-pointed " + fixed + " host resources in " + activity.javaClass.name,
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "adoptHostResources failed", t)
        }
    }

    /** onNewIntent: hand the clone its own intent, not the stub's. */
    @JvmStatic
    fun unwrap(intent: Intent?): Intent? {
        if (intent == null || !intent.hasExtra(X_CLONE)) return intent
        val inner = pending[intent.getLongExtra(X_TOKEN, -1L)] ?: return intent
        VineRuntime.get(intent.getStringExtra(X_CLONE) ?: return intent)?.let { inner.setExtrasClassLoader(it.loader) }
        return inner
    }

    @JvmStatic
    fun rewrite(who: Context?, intent: Intent?, fromActivity: Boolean): Intent? {
        if (intent == null) return null
        val app = guestOf(who) ?: cloneFor(intent) ?: return intent
        val pkg = app.guest.pkg
        var comp = intent.component
        // A screen asked for by package only must not open the installed app
        if (app.beta && comp == null && intent.getPackage() == pkg) {
            comp = VineHost.app.packageManager.resolveActivity(intent, 0)?.activityInfo
                ?.let { ComponentName(pkg, it.name) }
            if (comp == null) return Intent(intent).setPackage(hostPkg)
        }
        val name: String = if (comp != null) {
            if (comp.packageName != pkg) return intent
            comp.className
        } else if (intent.getPackage() == pkg && intent.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_LAUNCHER)
        ) {
            app.launcherClass ?: return intent
        } else {
            return intent
        }
        // Even a screen Vine does not recognise stays inside the clone, so it can never open the
        // real installed app by accident
        if (!app.beta) {
            return stubIntent(stubName(maxOf(VineHost.slot, 0)), app.clone.id, name, Intent(intent).setClassName(pkg, name))
                .apply { flags = intent.flags and Intent.FLAG_ACTIVITY_NO_ANIMATION }
        }
        val cls = app.activityInfo(name)?.targetActivity ?: name
        val ai = app.activityInfo(cls)
        val stub = VineStubs.pick(maxOf(VineHost.slot, 0), cls, translucent(app, ai))
        val ownTask = VineSettings.load(VineStore(VineHost.app), app.clone.id).ownTask
        val plan = VineFlags.plan(intent.flags, ai?.launchMode ?: 0, ownTask, fromActivity, stub.exact)
        if (app.engine2) {
            VineScreenTrace.note(
                app.clone.id,
                "open " + cls.substringAfterLast('.') + " flags=0x" + Integer.toHexString(intent.flags) +
                    " used=0x" + Integer.toHexString(plan.flags) + (if (plan.finishOthers) " closing the others" else ""),
            )
        }
        if (plan.finishOthers) finishScreens()
        return stubIntent(stub.name, app.clone.id, cls, Intent(intent).setClassName(pkg, name)).apply {
            flags = plan.flags
        }
    }

    /** Stands in for CLEAR_TASK when the clone shares the Phone app's task. */
    private fun finishScreens() {
        // Taken now, so the screen about to be opened is not in the list
        val old = synchronized(screens) { screens.mapNotNull { it.get() } }
        Handler(Looper.getMainLooper()).post { old.forEach { if (!it.isFinishing) it.finish() } }
    }

    /** Dialog style screens need a see-through stub, or the screen behind them turns black. */
    private fun translucent(app: VineApp, ai: ActivityInfo?): Boolean = try {
        val res = ai?.themeResource?.takeIf { it != 0 } ?: app.info.theme
        if (res == 0) false else {
            val theme = app.resources.newTheme().apply { applyStyle(res, true) }
            val a = theme.obtainStyledAttributes(
                intArrayOf(android.R.attr.windowIsTranslucent, android.R.attr.windowIsFloating),
            )
            val yes = a.getBoolean(0, false) || a.getBoolean(1, false)
            a.recycle()
            yes
        }
    } catch (t: Throwable) {
        false
    }

    /** A blank page often raises no error, so note what each screen holds a while after it opens. */
    private fun checkScreenLater(activity: Activity, cloneId: String) {
        val ref = WeakReference(activity)
        Handler(Looper.getMainLooper()).postDelayed({
            val a = ref.get() ?: return@postDelayed
            if (a.isDestroyed || a.isFinishing) return@postDelayed
            runCatching {
                val content = a.window.decorView.findViewById<ViewGroup>(android.R.id.content)
                boot(
                    cloneId,
                    "after 8s " + a.javaClass.name + " attached=" + a.window.decorView.isAttachedToWindow +
                        " focus=" + a.hasWindowFocus() + " views=" + describe(content, 0),
                )
            }
        }, 8000)
    }

    private fun describe(v: View?, depth: Int): String {
        if (v == null) return "none"
        val name = v.javaClass.simpleName + if (v.visibility == View.VISIBLE) "" else "(hidden)"
        if (v !is ViewGroup || depth >= 4) return name
        return name + "[" + (0 until minOf(v.childCount, 4)).joinToString(",") { describe(v.getChildAt(it), depth + 1) } + "]"
    }

    /**
     * The clone this intent is meant for. Needed because a start from the app's Application
     * context reaches Android's hook with a plain Phone app context, which says nothing.
     */
    private fun cloneFor(intent: Intent): VineApp? {
        if (VineHost.slot < 0) return null
        val app = VineRuntime.get(VineHost.currentClone ?: return null) ?: return null
        val target = intent.component?.packageName ?: intent.getPackage()
        return app.takeIf { target == it.guest.pkg }
    }

    /**
     * A start from outside any screen is handed to the clone's front screen, so it opens in the
     * same task, inside the Phone app. Without this it would leave for the installed original.
     */
    @JvmStatic
    fun startFromScreen(intent: Intent?, options: Bundle?): Boolean {
        if (intent == null || cloneFor(intent) == null) return false
        val open = synchronized(screens) { screens.mapNotNull { it.get() } }
            .filter { !it.isFinishing && !it.isDestroyed }
        val top = open.lastOrNull { it.hasWindowFocus() } ?: open.lastOrNull() ?: return false
        Handler(Looper.getMainLooper()).post {
            try {
                top.startActivity(intent, options)
            } catch (t: Throwable) {
                Log.e(TAG, "screen not opened: ${intent.component}", t)
            }
        }
        return true
    }

    /** Points every Resources object that cannot see the clone's apk at the clone's resources. */
    private fun repoint(app: VineApp): Int =
        VineResAdopt.live().count { VineResAdopt.adoptForeign(it, app.guest.resources, app.apks[0].path) }

    /**
     * Android reports "created" from inside Activity.onCreate: after the app has built its own
     * Resources wrappers for the screen, and before it inflates the layout.
     */
    private fun repointWhenCreated(activity: Activity, app: VineApp) {
        if (Build.VERSION.SDK_INT < 29) return
        activity.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, state: Bundle?) {
                val fixed = runCatching { repoint(app) }.getOrDefault(0)
                if (fixed > 0) boot(app.clone.id, "on create re-pointed $fixed for ${a.javaClass.name}")
            }
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, out: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    private val reopened = HashSet<String>()
    private val abandoned = WeakHashMap<Activity, Boolean>()

    /**
     * A screen still could not find its layout. onCreate cannot run twice on one object, so
     * re-point the resources that now exist, drop this screen and open a fresh one. Once only.
     */
    @JvmStatic
    fun reopenRepaired(activity: Activity): Boolean {
        val app = VineRuntime.findByLoader(activity.javaClass.classLoader) ?: return false
        if (!app.beta || !reopened.add(activity.javaClass.name)) return false
        val fixed = repoint(app)
        boot(app.clone.id, "missing resource, re-pointed $fixed, reopening ${activity.javaClass.name}")
        if (fixed == 0) return false
        abandoned[activity] = true
        val again = Intent(activity.intent)
        // Its onCreate never finished, and Android crashes the process over that unless told otherwise
        markCalled(activity)
        // Whoever opened this screen for a result (a picked photo, a crop) still gets it
        if (activity.callingActivity != null) again.addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
        // Finished first, so a singleTop screen cannot be handed back to this broken one
        activity.finish()
        activity.startActivity(again)
        return true
    }

    @JvmStatic
    fun markCalled(activity: Activity) = setField(Activity::class.java, activity, "mCalled", true)

    /** True for a half built screen dropped by [reopenRepaired]; its cleanup may fail. */
    @JvmStatic
    fun isAbandoned(activity: Activity): Boolean = abandoned.containsKey(activity)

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

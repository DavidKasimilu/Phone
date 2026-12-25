package com.example.vine.runtime

import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Message
import android.util.Log
import com.example.vine.VineStore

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
        if (VineHost.slot >= 0) {
            try {
                installEarlyStart(atClass, thread!!)
            } catch (t: Throwable) {
                Log.w("Vine", "early start not installed", t)
            }
        }
    }

    /**
     * Instagram and Facebook finish part of their setup between their Application starting and
     * their first screen opening. Android starts an installed app's Application before it handles
     * the launch request, so do the same here: put the request back in the queue, start the
     * Application, and let the screen open when its turn comes again.
     */
    private fun installEarlyStart(atClass: Class<*>, thread: Any) {
        val handler = atClass.getDeclaredField("mH").apply { isAccessible = true }.get(thread) as Handler
        val field = Handler::class.java.getDeclaredField("mCallback").apply { isAccessible = true }
        val previous = field.get(handler) as Handler.Callback?
        val launch = Class.forName("android.app.ActivityThread\$H")
            .getDeclaredField("EXECUTE_TRANSACTION").apply { isAccessible = true }.getInt(null)
        // Set while a launch request waits its second turn. Requests that arrive in between are
        // about a screen that does not exist yet, so they are kept back and replayed after it.
        var waiting: Any? = null
        val held = ArrayList<Message>()
        field.set(handler, Handler.Callback { msg ->
            val transaction = if (msg.what == launch) msg.obj else null
            val app = if (transaction != null && waiting == null) needingEarlyStart(transaction) else null
            when {
                app != null -> {
                    waiting = transaction
                    // Shows in the clone's log that this version of the early start is installed
                    VineReports.append(VineStore(VineHost.app), app.clone.id, "boot.txt", "early start v2")
                    // Queued first: the app can see a screen is waiting, as on a normal cold start
                    handler.sendMessage(Message.obtain(msg))
                    // With the installed-app path (Instagram) Android builds the Application itself
                    if (app.engine2) VineEngine2.beforeNewActivity(Intent().setClassName(app.guest.pkg, ""))
                    else VineLaunch.ensureApplication(app)
                    true
                }
                transaction != null && waiting === transaction -> {
                    waiting = null
                    handler.dispatchMessage(Message.obtain(msg))
                    val later = ArrayList(held)
                    held.clear()
                    later.forEach { handler.dispatchMessage(it) }
                    true
                }
                transaction != null && waiting != null -> {
                    held.add(Message.obtain(msg))
                    true
                }
                else -> previous?.handleMessage(msg) ?: false
            }
        })
    }

    /**
     * The clone this launch request opens, if its Application must be started first. Instagram
     * requests are also rewritten here so Android loads the clone like an installed app; its own
     * session setup never completes when Vine builds the screens itself. Every screen is
     * rewritten, not only the first.
     */
    private fun needingEarlyStart(transaction: Any): VineApp? = try {
        VineEngine2.transactionItems(transaction)
            .filterNotNull()
            .filter { it.javaClass.name == "android.app.servertransaction.LaunchActivityItem" }
            .firstNotNullOfOrNull { item ->
                val intent = item.javaClass.getDeclaredField("mIntent")
                    .apply { isAccessible = true }.get(item) as? Intent
                intent?.getStringExtra(VineLaunch.X_CLONE)
            }
            ?.let { VineLaunch.ensureLoaded(it) }
            ?.takeIf { app ->
                app.beta && (app.clone.pkg.startsWith("com.instagram.") || app.clone.pkg.startsWith("com.facebook."))
            }
            ?.also { app ->
                if (app.clone.pkg.startsWith("com.instagram.")) {
                    try {
                        VineEngine2.rewriteTransaction(transaction)
                    } catch (t: Throwable) {
                        VineReports.append(
                            VineStore(VineHost.app), app.clone.id, "swallowed.txt",
                            "installed-app launch not used:\n" + Log.getStackTraceString(t).take(900),
                        )
                    }
                }
            }
            ?.takeIf { it.application == null }
    } catch (t: Throwable) {
        Log.w("Vine", "early start skipped", t)
        null
    }
}

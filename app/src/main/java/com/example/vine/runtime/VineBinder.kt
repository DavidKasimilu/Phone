package com.example.vine.runtime

import android.accounts.AccountManager
import android.content.ComponentName
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.example.vine.VineStore
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * System services refuse a call that names the clone's package, because this process belongs to
 * the Phone app. A refused call is repeated under the Phone app's name. Calls Android accepts are
 * passed through untouched. Widgets cannot exist for a clone, so those calls get an empty answer.
 * WhatsApp asks about the phone, SIM and calls, so its clones have those services covered too.
 */
object VineBinder {
    private val services = arrayOf(
        "appwidget", "notification", "shortcut", "alarm", "audio", "location", "clipboard", "usagestats", "appops",
        "connectivity", "wifi", "power", "content", "account", "autofill",
    )
    // Only for the apps listed here, so that other clones behave exactly as before
    private val phoneDetailApps = setOf("com.whatsapp", "com.whatsapp.w4b")
    private val phoneServices = arrayOf("phone", "isub", "iphonesubinfo", "telecom", "telephony.registry")
    private var installed = false

    /** Clone process only, before the clone's code has asked for any of these services. */
    @Synchronized
    fun install(guestPkg: String, hostPkg: String) {
        if (installed || VineHost.slot < 0) return
        installed = true
        val phoneDetails = guestPkg in phoneDetailApps
        for (name in if (phoneDetails) services + phoneServices else services) {
            try {
                wrap(name, guestPkg, hostPkg)
            } catch (t: Throwable) {
                Log.w("Vine", "service $name not wrapped", t)
            }
        }
        // Cached by Android on first use; make it ask again so it receives the wrapped one
        if (phoneDetails) {
            for (field in arrayOf("sITelephony", "sISub", "sIPhoneSubInfo")) {
                runCatching {
                    android.telephony.TelephonyManager::class.java.getDeclaredField(field)
                        .apply { isAccessible = true }.set(null, null)
                }
            }
        }
        runCatching {
            android.content.ContentResolver::class.java.getDeclaredField("sContentService")
                .apply { isAccessible = true }.set(null, null)
        }
        runCatching {
            android.app.NotificationManager::class.java.getDeclaredField("sService")
                .apply { isAccessible = true }.set(null, null)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun wrap(name: String, guest: String, host: String) {
        val manager = Class.forName("android.os.ServiceManager")
        val real = manager.getDeclaredMethod("getService", String::class.java)
            .apply { isAccessible = true }.invoke(null, name) as? IBinder ?: return
        val descriptor = real.interfaceDescriptor ?: return
        val type = Class.forName(descriptor)
        val service = Class.forName("$descriptor\$Stub").getDeclaredMethod("asInterface", IBinder::class.java)
            .apply { isAccessible = true }.invoke(null, real)!!

        val icons = if (name == "notification") VineNotifications() else null

        val wrapped = Proxy.newProxyInstance(type.classLoader, arrayOf(type), InvocationHandler { _, m, a ->
            val args: Array<Any?> = a ?: emptyArray()
            // Android cannot read the clone's icons and layouts, and a bad notification kills the app
            icons?.clean(args)
            // Autofill never answers about a screen named after the clone, and the app freezes
            // waiting for it. So it is told the Phone app's name from the start.
            if (name == "autofill") {
                for (i in args.indices) {
                    val screen = args[i] as? ComponentName ?: continue
                    if (screen.packageName == guest) args[i] = ComponentName(host, screen.className)
                }
            }
            val named = args.any { it == guest || (it as? ComponentName)?.packageName == guest }
            if (named && name == "appwidget") {
                empty(m.returnType)
            } else {
                try {
                    call(service, m, args)
                } catch (e: SecurityException) {
                    note("refused " + name + "." + m.name + (if (named) ", retried" else "") + ": " + e.message)
                    // Accounts and sync belong to the installed app's signature: the clone is told
                    // "no" instead of crashing on the refusal
                    if (name == "content" || name == "account") {
                        // Calls that answer through a callback must still answer, or the app waits forever
                        if (name == "account") answerRefused(args, e)
                        return@InvocationHandler empty(m.returnType)
                    }
                    if (!named) throw e
                    val renamed: Array<Any?> = args.map {
                        when {
                            it == guest -> host
                            it is ComponentName && it.packageName == guest -> ComponentName(host, it.className)
                            else -> fresh(it)
                        }
                    }.toTypedArray()
                    try {
                        call(service, m, renamed)
                    } catch (again: SecurityException) {
                        // Shortcuts and notification settings carry the clone's name inside them, so
                        // Android can refuse twice. The app manages without them; a crash it cannot.
                        if (name != "shortcut" && name != "notification") throw again
                        note("refused again " + name + "." + m.name + ": " + again.message)
                        empty(m.returnType)
                    }
                }
            }
        })
        val binder = Proxy.newProxyInstance(IBinder::class.java.classLoader, arrayOf(IBinder::class.java),
            InvocationHandler { _, m, a ->
                if (m.name == "queryLocalInterface") wrapped else call(real, m, a ?: emptyArray())
            }) as IBinder
        val cache = manager.getDeclaredField("sCache").apply { isAccessible = true }.get(null)
        (cache as MutableMap<String, IBinder>)[name] = binder
    }

    /**
     * Android's list wrappers can be sent only once, and the refused call already sent this one,
     * so the retry needs a new wrapper around the same list.
     */
    private fun fresh(arg: Any?): Any? {
        if (arg == null || !arg.javaClass.name.endsWith("ParceledListSlice")) return arg
        val list = arg.javaClass.getMethod("getList").invoke(arg)
        return arg.javaClass.getConstructor(List::class.java).newInstance(list)
    }

    private fun answerRefused(args: Array<Any?>, error: SecurityException) {
        runCatching {
            val type = Class.forName("android.accounts.IAccountManagerResponse")
            val response = args.firstOrNull { type.isInstance(it) } ?: return
            // Posted, because the caller expects the answer after this call has returned
            Handler(Looper.getMainLooper()).post {
                runCatching {
                    type.getMethod("onError", Int::class.javaPrimitiveType, String::class.java)
                        .invoke(response, AccountManager.ERROR_CODE_BAD_REQUEST, error.message ?: "refused")
                }
            }
        }
    }

    private val noted = HashSet<String>()

    /** Each different refusal once, so the clone's log shows what Android turned down. */
    private fun note(line: String) {
        val id = VineHost.currentClone ?: return
        synchronized(noted) { if (noted.size >= 20 || !noted.add(line)) return }
        VineReports.append(VineStore(VineHost.app), id, "swallowed.txt", line)
    }

    private fun call(target: Any, m: Method, args: Array<Any?>): Any? = try {
        m.invoke(target, *args)
    } catch (e: InvocationTargetException) {
        throw e.cause ?: e
    }

    private fun empty(type: Class<*>): Any? = when {
        type == java.lang.Boolean.TYPE -> false
        type == java.lang.Integer.TYPE -> 0
        type == java.lang.Long.TYPE -> 0L
        type.isArray -> java.lang.reflect.Array.newInstance(type.componentType!!, 0)
        type.name.endsWith("ParceledListSlice") -> runCatching {
            type.getConstructor(List::class.java).newInstance(ArrayList<Any?>())
        }.getOrNull()
        // Apps loop over these without a null check
        type == List::class.java -> ArrayList<Any?>()
        type == Map::class.java -> HashMap<Any?, Any?>()
        else -> null
    }
}

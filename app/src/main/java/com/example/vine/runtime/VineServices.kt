package com.example.vine.runtime

import android.app.Application
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.example.vine.VineStore
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap

/** Runs a clone's own services inside the clone process, without involving Android's service manager. */
object VineServices {
    private class Rec(val key: String, val svc: Service) {
        var started = false
        var startId = 0
        var binder: IBinder? = null
        var bindIntent: Intent? = null
        val conns = LinkedHashMap<ServiceConnection, ComponentName>()
    }

    private val live = HashMap<String, Rec>()
    private val main = Handler(Looper.getMainLooper())

    /** Connections bound here. Readable from any thread, so unbind can answer without waiting. */
    private val bound: MutableSet<ServiceConnection> = ConcurrentHashMap.newKeySet()

    /**
     * Services run on the main thread, and the caller is never made to wait for that, as with
     * Android's own startService and bindService. Waiting here froze Instagram: the main thread
     * needed something the waiting thread was still holding.
     */
    private fun onMain(app: VineApp, what: String, block: () -> Unit) {
        val task = Runnable {
            try {
                block()
            } catch (t: Throwable) {
                Log.w("Vine", "service $what failed", t)
                VineReports.append(
                    VineStore(VineHost.app), app.clone.id, "swallowed.txt",
                    "service " + what + " failed:\n" + Log.getStackTraceString(t).take(900),
                )
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) task.run() else main.post(task)
    }

    fun start(app: VineApp, cls: String, intent: Intent): ComponentName {
        onMain(app, "start $cls") {
            val rec = obtain(app, cls) ?: return@onMain
            rec.started = true
            rec.svc.onStartCommand(intent, 0, ++rec.startId)
        }
        return ComponentName(app.guest.pkg, cls)
    }

    fun stop(app: VineApp, cls: String): Boolean {
        onMain(app, "stop $cls") {
            val rec = live[app.clone.id + "/" + cls] ?: return@onMain
            rec.started = false
            destroyIfIdle(rec)
        }
        return true
    }

    fun bind(app: VineApp, cls: String, intent: Intent, conn: ServiceConnection): Boolean {
        bound.add(conn)
        onMain(app, "bind $cls") {
            // Unbound again before its turn came
            if (conn !in bound) return@onMain
            val rec = obtain(app, cls) ?: return@onMain
            val cn = ComponentName(app.guest.pkg, cls)
            if (rec.bindIntent == null) {
                rec.bindIntent = intent
                rec.binder = rec.svc.onBind(intent)
            }
            rec.conns[conn] = cn
            val b = rec.binder
            main.post {
                if (conn in bound) {
                    if (b != null) conn.onServiceConnected(cn, b)
                    else if (Build.VERSION.SDK_INT >= 28) conn.onNullBinding(cn)
                }
            }
        }
        return true
    }

    /** True when the connection belonged to one of our services. */
    fun unbind(conn: ServiceConnection): Boolean {
        if (!bound.remove(conn)) return false
        val task = Runnable {
            val rec = live.values.firstOrNull { it.conns.containsKey(conn) } ?: return@Runnable
            rec.conns.remove(conn)
            if (rec.conns.isEmpty()) {
                runCatching { rec.svc.onUnbind(rec.bindIntent) }
                rec.bindIntent = null
                rec.binder = null
                destroyIfIdle(rec)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) task.run() else main.post(task)
        return true
    }

    private fun destroyIfIdle(rec: Rec) {
        if (!rec.started && rec.conns.isEmpty()) {
            try {
                rec.svc.onDestroy()
            } catch (t: Throwable) {
                Log.w("Vine", "service onDestroy failed", t)
            }
            live.remove(rec.key)
        }
    }

    private fun obtain(app: VineApp, cls: String): Rec? {
        val key = app.clone.id + "/" + cls
        live[key]?.let { return it }
        if (app.application == null) app.createApplication()

        val svc = app.loader.loadClass(cls).getDeclaredConstructor()
            .apply { isAccessible = true }.newInstance() as Service
        val ctx = if (app.engine2) {
            val real = VineEngine2.realBase(app.application!!)
            VineContext(real, app.guest, real.resources)
        } else {
            VineContext(VineHost.app, app.guest)
        }
        val attach = Service::class.java.declaredMethods.first { it.name == "attach" }
            .apply { isAccessible = true }
        val args = attach.parameterTypes.map { t ->
            when (t) {
                Context::class.java -> ctx
                String::class.java -> cls
                IBinder::class.java -> Binder()
                Application::class.java -> app.application
                Any::class.java -> activityManagerStub()
                else -> null
            }
        }
        attach.invoke(svc, *args.toTypedArray())
        svc.onCreate()
        return Rec(key, svc).also { live[key] = it }
    }

    /** Service.attach wants an IActivityManager; foreground/stop calls on it do nothing for now. */
    private fun activityManagerStub(): Any? = try {
        val c = Class.forName("android.app.IActivityManager")
        Proxy.newProxyInstance(c.classLoader, arrayOf(c)) { _, m, _ ->
            when (m.returnType) {
                java.lang.Boolean.TYPE -> false
                Integer.TYPE -> 0
                java.lang.Long.TYPE -> 0L
                else -> null
            }
        }
    } catch (t: Throwable) {
        null
    }
}

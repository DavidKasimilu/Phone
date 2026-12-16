package com.example.vine.runtime

import android.app.ActivityManager
import android.content.Context

/** Picks which clone process (slot) a clone runs in. Reuses its slot while it is still running. */
object VineSlots {
    /** True when this clone's process is still alive, so a second tap must not wipe its logs. */
    fun runsClone(ctx: Context, cloneId: String): Boolean {
        val prefs = ctx.getSharedPreferences("vine_slots", Context.MODE_PRIVATE)
        val am = ctx.getSystemService(ActivityManager::class.java)
        val running = am?.runningAppProcesses.orEmpty()
            .map { VineHost.slotOf(it.processName) }.filter { it >= 0 }.toSet()
        return (0 until VineHost.SLOTS).any { it in running && prefs.getString("s$it", null) == cloneId }
    }

    /** Moves the running clone's task to the front. False when it has no task to show. */
    fun bringToFront(ctx: Context, slot: Int): Boolean {
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return false
        val name = "com.example.vine.VineStub$slot"
        for (t in am.appTasks.orEmpty()) {
            val info = try { t.taskInfo } catch (_: Throwable) { continue }
            if (info.baseIntent.component?.className == name) {
                t.moveToFront()
                return true
            }
        }
        return false
    }

    fun runningCloneIds(ctx: Context): Set<String> {
        val prefs = ctx.getSharedPreferences("vine_slots", Context.MODE_PRIVATE)
        val am = ctx.getSystemService(ActivityManager::class.java)
        return am?.runningAppProcesses.orEmpty()
            .map { VineHost.slotOf(it.processName) }.filter { it >= 0 }
            .mapNotNull { prefs.getString("s$it", null) }.toSet()
    }

    /** Ends the clone's process. The clone's data stays. */
    fun stop(ctx: Context, cloneId: String) {
        val prefs = ctx.getSharedPreferences("vine_slots", Context.MODE_PRIVATE)
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return
        for (p in am.runningAppProcesses.orEmpty()) {
            val s = VineHost.slotOf(p.processName)
            if (s >= 0 && prefs.getString("s$s", null) == cloneId) android.os.Process.killProcess(p.pid)
        }
    }

    @Synchronized
    fun pick(ctx: Context, cloneId: String): Int? {
        val prefs = ctx.getSharedPreferences("vine_slots", Context.MODE_PRIVATE)
        val am = ctx.getSystemService(ActivityManager::class.java)
        val running = am?.runningAppProcesses.orEmpty()
            .map { VineHost.slotOf(it.processName) }.filter { it >= 0 }.toSet()
        val now = System.currentTimeMillis()

        for (s in 0 until VineHost.SLOTS) {
            if (s in running && prefs.getString("s$s", null) == cloneId) return claim(prefs, s, cloneId, now)
        }
        for (s in 0 until VineHost.SLOTS) {
            val starting = now - prefs.getLong("t$s", 0L) < 8000L && prefs.getString("s$s", null) != cloneId
            if (s !in running && !starting) return claim(prefs, s, cloneId, now)
        }
        return null
    }

    private fun claim(prefs: android.content.SharedPreferences, s: Int, id: String, now: Long): Int {
        prefs.edit().putString("s$s", id).putLong("t$s", now).apply()
        return s
    }
}

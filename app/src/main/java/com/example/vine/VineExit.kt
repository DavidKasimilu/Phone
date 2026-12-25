package com.example.vine

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build

/** Why Android last stopped a clone process (native crash, out of memory, ANR ...). */
object VineExit {
    fun recent(ctx: Context): String {
        if (Build.VERSION.SDK_INT < 30) return ""
        return try {
            val am = ctx.getSystemService(ActivityManager::class.java) ?: return ""
            val list = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 10)
                .take(6)
            if (list.isEmpty()) "" else "== exits\n" + list.joinToString("\n") { i ->
                i.processName + " reason=" + reason(i.reason) + " status=" + i.status + " " +
                    (i.description ?: "") + " " + (System.currentTimeMillis() - i.timestamp) / 1000 + "s ago"
            } + nativeCrash(list)
        } catch (t: Throwable) {
            ""
        }
    }

    /** The stack of the newest native crash of a clone process. Android 12 and newer keep it. */
    private fun nativeCrash(list: List<ApplicationExitInfo>): String {
        if (Build.VERSION.SDK_INT < 31) return ""
        val exit = list.firstOrNull {
            it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE && it.processName.contains(":v")
        } ?: return ""
        return try {
            val data = exit.traceInputStream?.use { it.readBytes() } ?: return ""
            "\n== native crash " + exit.processName + "\n" + VineTombstone.describe(data)
        } catch (t: Throwable) {
            "\n== native crash\nnot read: " + t.message
        }
    }

    private fun reason(r: Int): String = when (r) {
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        else -> r.toString()
    }
}

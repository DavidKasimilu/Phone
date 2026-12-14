package com.example.vine.runtime

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.example.vine.VineStore

/**
 * Inside a clone process: if the main thread stops answering for a few seconds, record exactly
 * where it is stuck. This is what turns "it froze" into something fixable.
 */
object VineWatchdog {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var lastBeat = SystemClock.uptimeMillis()
    private var started = false

    @Synchronized
    fun start() {
        if (started) return
        started = true
        val beat = object : Runnable {
            override fun run() {
                lastBeat = SystemClock.uptimeMillis()
                main.postDelayed(this, 500)
            }
        }
        main.post(beat)

        val watcher = Thread {
            var lastDump = 0L
            while (true) {
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                val now = SystemClock.uptimeMillis()
                val stalled = now - lastBeat
                if (stalled > 3500 && now - lastDump > 12000) {
                    lastDump = now
                    try {
                        val stack = Looper.getMainLooper().thread.stackTrace.joinToString("\n") { "\tat $it" }
                        val text = "main thread stalled " + stalled + "ms\n" + stack
                        val id = VineHost.currentClone
                        if (id != null) VineReports.append(VineStore(VineHost.app), id, "anr.txt", text)
                        else VineReports.writeGlobal(VineStore(VineHost.app), "(no clone yet) $text")
                    } catch (_: Throwable) {
                    }
                }
            }
        }
        watcher.name = "VineWatchdog"
        watcher.isDaemon = true
        watcher.start()
    }
}

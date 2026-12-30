package com.example.vine

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.vine.runtime.VineHost
import com.example.vine.runtime.VineReports
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Writes the logs of every clone into one text file in Downloads/logs. */
object VineLogExport {
    private const val FOLDER = "logs"

    /** Returns the path of the saved file, relative to shared storage. Call off the main thread. */
    fun save(ctx: Context, store: VineStore): String {
        val now = Date()
        val name = "vine-logs-" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(now) + ".txt"
        write(ctx, name, build(ctx, store, now))
        return Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER + "/" + name
    }

    private fun build(ctx: Context, store: VineStore, now: Date): String {
        val clones = store.load()
        // Two clones of one app share a label, so those also get a number
        val seen = HashMap<String, Int>()
        val names = clones.associate { c ->
            val n = (seen[c.label] ?: 0) + 1
            seen[c.label] = n
            c.id to if (clones.count { it.label == c.label } > 1) "${c.label} #$n" else c.label
        }

        val out = StringBuilder()
        out.append("Vine logs\n")
        out.append("Saved: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(now)).append('\n')
        out.append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            .append(", Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        out.append("Apps in this file: ").append(names.values.joinToString(", ").ifEmpty { "none" }).append('\n')

        for (c in clones) {
            val app = names[c.id] ?: c.label
            val s = VineSettings.load(store, c.id)
            out.append("\n\n######## APP: ").append(app).append(" ########\n")
            out.append("package=").append(c.pkg).append(" version=").append(c.versionName)
                .append(" (").append(c.versionCode).append(") clone id=").append(c.id).append('\n')
            out.append("extra compatibility=").append(s.engine2).append(" separate window=").append(s.ownTask).append('\n')
            val current = section { VineReports.read(store, c.id) }
            out.append("\n---- ").append(app).append(": latest run ----\n")
            out.append(current.ifBlank { "No logs\n" })
            val previous = section { VineReports.readPrevious(store, c.id) }
            if (previous.isNotBlank()) {
                out.append("\n---- ").append(app).append(": run before that ----\n").append(previous)
            }
        }

        out.append("\n\n######## SHARED BY ALL APPS ########\n")
        out.append(section { processes(ctx, names) })
        var shared = section { VineReports.readGlobal(store) } + "\n" +
            section { VineExit.recent(ctx) } + "\n" +
            section { VineLogcat.recent(read = 20000, keepLast = 1500, width = 1000, warnings = true) }
        // Clone ids mean nothing to a reader
        names.forEach { (id, label) -> shared = shared.replace("clone=$id", "clone=$label") }
        out.append(shared).append('\n')
        return out.toString()
    }

    /** Which app each clone process belongs to, to match the pids and ":v0" names below. */
    private fun processes(ctx: Context, names: Map<String, String>): String {
        val prefs = ctx.getSharedPreferences("vine_slots", Context.MODE_PRIVATE)
        val running = ctx.getSystemService(ActivityManager::class.java)?.runningAppProcesses.orEmpty()
        val out = StringBuilder("== clone processes\n")
        for (slot in 0 until VineHost.SLOTS) {
            val app = names[prefs.getString("s$slot", null)] ?: continue
            val pid = running.firstOrNull { VineHost.slotOf(it.processName) == slot }?.pid
            out.append(":v").append(slot).append(" last used by ").append(app)
                .append(if (pid != null) ", running, pid $pid" else ", not running").append('\n')
        }
        return out.toString()
    }

    /** One unreadable source must not lose the rest of the file. */
    private fun section(read: () -> String): String = try {
        read()
    } catch (t: Throwable) {
        "not read: " + t.javaClass.simpleName + " " + t.message + "\n"
    }

    private fun write(ctx: Context, name: String, text: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("can't create file")
            try {
                (resolver.openOutputStream(uri) ?: throw IOException("can't open file"))
                    .use { it.write(text.toByteArray()) }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
        } else {
            // Needs the storage permission on these old versions
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER)
            dir.mkdirs()
            File(dir, name).writeText(text)
        }
    }
}

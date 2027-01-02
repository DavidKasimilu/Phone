package com.example.vine.runtime

import com.example.vine.VineStore
import java.io.File

/** Launch report and crash trace of a clone, written by its own process, read by the UI. */
object VineReports {
    private fun file(store: VineStore, id: String, name: String) = File(store.cloneDir(id), name)

    fun write(store: VineStore, id: String, name: String, text: String) {
        runCatching { file(store, id, name).writeText(text.take(16000)) }
    }

    /**
     * Adds to the end of the file without reading it. Only a file that has grown past [TRIM_AT]
     * is read and cut back to its latest [KEEP] characters.
     */
    @Synchronized
    fun append(store: VineStore, id: String, name: String, text: String) {
        runCatching {
            val f = file(store, id, name)
            if (f.length() > TRIM_AT) f.writeText(f.readText().takeLast(KEEP))
            f.appendText(text + "\n")
        }
    }

    private const val KEEP = 30000
    private const val TRIM_AT = 40000L

    /** Last crash in any clone process, even one that happened before a clone was identified. */
    fun writeGlobal(store: VineStore, text: String) {
        runCatching { File(store.root, "last_crash.txt").writeText(text.take(8000)) }
    }

    fun readGlobal(store: VineStore): String {
        val f = File(store.root, "last_crash.txt")
        if (!f.exists()) return ""
        val age = (System.currentTimeMillis() - f.lastModified()) / 1000
        return "== last crash in any clone process (" + age + "s ago)\n" + f.readText()
    }

    /** Keeps the last run's logs, so opening a crashed app again does not lose them. */
    fun keepPrevious(store: VineStore, id: String) {
        val text = read(store, id)
        if (text.isNotBlank()) runCatching { file(store, id, "previous.txt").writeText(text.takeLast(60000)) }
    }

    fun readPrevious(store: VineStore, id: String): String =
        file(store, id, "previous.txt").takeIf { it.exists() }?.readText() ?: ""

    fun clear(store: VineStore, id: String) {
        file(store, id, "report.txt").delete()
        file(store, id, "crash.txt").delete()
        file(store, id, "swallowed.txt").delete()
        file(store, id, "boot.txt").delete()
        file(store, id, "anr.txt").delete()
        file(store, id, "start.txt").delete()
        file(store, id, "screens.txt").delete()
    }

    fun read(store: VineStore, id: String): String =
        listOf("boot.txt", "report.txt", "crash.txt", "swallowed.txt", "screens.txt", "start.txt", "anr.txt").mapNotNull { n ->
            file(store, id, n).takeIf { it.exists() }?.readText()?.let { "== $n\n$it" }
        }.joinToString("\n")
}

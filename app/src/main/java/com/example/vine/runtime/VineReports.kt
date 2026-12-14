package com.example.vine.runtime

import com.example.vine.VineStore
import java.io.File

/** Launch report and crash trace of a clone, written by its own process, read by the UI. */
object VineReports {
    private fun file(store: VineStore, id: String, name: String) = File(store.cloneDir(id), name)

    fun write(store: VineStore, id: String, name: String, text: String) {
        runCatching { file(store, id, name).writeText(text.take(16000)) }
    }

    fun append(store: VineStore, id: String, name: String, text: String) {
        runCatching {
            val f = file(store, id, name)
            val old = if (f.exists()) f.readText().takeLast(6000) else ""
            f.writeText(old + text + "\n")
        }
    }

    fun clear(store: VineStore, id: String) {
        file(store, id, "report.txt").delete()
        file(store, id, "crash.txt").delete()
        file(store, id, "swallowed.txt").delete()
    }

    fun read(store: VineStore, id: String): String =
        listOf("report.txt", "crash.txt", "swallowed.txt").mapNotNull { n ->
            file(store, id, n).takeIf { it.exists() }?.readText()?.let { "== $n\n$it" }
        }.joinToString("\n")
}

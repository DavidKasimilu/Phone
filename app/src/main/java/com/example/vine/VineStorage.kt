package com.example.vine

import android.content.Context
import android.system.Os
import android.system.OsConstants
import com.example.vine.runtime.VineSlots
import org.json.JSONArray
import java.io.File

/** What each clone takes up, and the files that deleted clones left behind. */
object VineStorage {
    data class Report(
        val cloneBytes: Map<String, Long>,
        val leftovers: List<File>,
        val leftoverBytes: Long,
    )

    // The Phone app's own preferences a clone falls back to: vine_<clone id>_<name>.xml
    private val clonePrefs = Regex("vine_([0-9a-f]{8})_.*\\.xml(\\.bak)?")

    /** Null when the clone list cannot be read: then nothing can safely be called a leftover. */
    fun scan(ctx: Context, store: VineStore): Report? {
        val known = knownIds(store) ?: return null
        val dirs = File(store.root, "clones").listFiles().orEmpty()
        val prefs = File(ctx.dataDir, "shared_prefs").listFiles().orEmpty().filter { f ->
            val id = clonePrefs.matchEntire(f.name)?.groupValues?.get(1)
            id != null && id !in known
        }
        // Web data is kept per clone process, not per clone, so it is only a leftover once no clone exists
        val web: List<File> = if (known.isNotEmpty()) emptyList() else {
            (ctx.dataDir.listFiles().orEmpty().asList() + ctx.cacheDir.listFiles().orEmpty().asList())
                .filter { file -> file.name.contains("webview", ignoreCase = true) && file.name.contains("_vine") }
        }
        val leftovers = dirs.filter { it.name !in known } + prefs + web
        return Report(
            cloneBytes = known.associateWith { size(store.cloneDir(it)) },
            leftovers = leftovers,
            leftoverBytes = leftovers.sumOf { size(it) },
        )
    }

    /** Looks again right before deleting, so a clone made since the screen opened is never touched. */
    fun clean(ctx: Context, store: VineStore) {
        val report = scan(ctx, store) ?: return
        report.leftovers.forEach {
            // A deleted clone that is still running would write its files back
            if (it.parentFile?.name == "clones") VineSlots.stop(ctx, it.name)
            delete(it)
        }
    }

    private fun knownIds(store: VineStore): Set<String>? = try {
        val index = File(store.root, "clones.json")
        if (!index.exists()) emptySet() else {
            val arr = JSONArray(index.readText())
            (0 until arr.length()).map { arr.getJSONObject(it).getString("id") }.toSet()
        }
    } catch (_: Exception) {
        null
    }

    // Links are never followed: what they point to may not belong to the clone
    private fun isFolder(f: File) = runCatching { OsConstants.S_ISDIR(Os.lstat(f.path).st_mode) }.getOrDefault(false)

    private fun size(f: File): Long =
        if (isFolder(f)) f.listFiles().orEmpty().sumOf { size(it) }
        else runCatching { Os.lstat(f.path).st_size }.getOrDefault(0L)

    private fun delete(f: File) {
        if (isFolder(f)) f.listFiles().orEmpty().forEach { delete(it) }
        f.delete()
    }
}

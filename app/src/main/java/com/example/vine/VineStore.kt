package com.example.vine

import android.content.Context
import org.json.JSONArray
import java.io.File

/**
 * Disk layout (everything private to the Phone app):
 *
 * filesDir/vine/clones.json
 * filesDir/vine/clones/<id>/apk/base.apk (+ split apks, read-only: Android 14 refuses writable dex)
 * filesDir/vine/clones/<id>/data/{files,cache,code_cache,databases,shared_prefs}
 * filesDir/vine/clones/<id>/icon.png
 */
class VineStore(context: Context) {
    val root: File = File(context.filesDir, "vine").apply { mkdirs() }
    private val index = File(root, "clones.json")

    fun cloneDir(id: String) = File(root, "clones/$id")
    fun apkDir(id: String) = File(cloneDir(id), "apk")
    fun dataDir(id: String) = File(cloneDir(id), "data")
    fun iconFile(id: String) = File(cloneDir(id), "icon.png")

    @Synchronized
    fun load(): List<VineClone> = try {
        if (!index.exists()) emptyList() else {
            val arr = JSONArray(index.readText())
            (0 until arr.length()).map { VineClone.fromJson(arr.getJSONObject(it)) }
                .filter { cloneDir(it.id).exists() }
        }
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    fun save(list: List<VineClone>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val tmp = File(root, "clones.json.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(index)) {
            index.writeText(arr.toString())
            tmp.delete()
        }
    }

    /** Back to a fresh install: removes everything the clone saved, keeps the app files. */
    fun clearData(id: String) {
        dataDir(id).deleteRecursively()
        File(cloneDir(id), "ext").deleteRecursively()
        listOf("files", "cache", "code_cache", "databases", "shared_prefs").forEach { File(dataDir(id), it).mkdirs() }
    }

    fun delete(id: String) {
        cloneDir(id).deleteRecursively()
    }
}

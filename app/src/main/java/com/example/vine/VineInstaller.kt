package com.example.vine

import android.content.Context
import android.graphics.Bitmap
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Phase 1 "clone": copy the installed APK(s) into Vine storage and create an empty private sandbox. */
object VineInstaller {

    suspend fun clone(
        ctx: Context,
        store: VineStore,
        pkg: String,
        existing: List<VineClone>,
        onProgress: (Float) -> Unit,
    ): VineClone = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val ai = try {
            pm.getApplicationInfo(pkg, 0)
        } catch (e: Exception) {
            throw VineException(VineError.FAILED, e)
        }
        val pi = pm.getPackageInfo(pkg, 0)

        val sources = listOf(ai.sourceDir) + (ai.splitSourceDirs?.toList() ?: emptyList())
        val files = sources.map { File(it) }
        val total = files.sumOf { it.length() }.coerceAtLeast(1L)
        if (store.root.usableSpace < total + 64L * 1024 * 1024) throw VineException(VineError.SPACE)

        val id = UUID.randomUUID().toString().take(8)
        try {
            val apkDir = store.apkDir(id).apply { mkdirs() }
            var done = 0L
            val buf = ByteArray(256 * 1024)
            files.forEachIndexed { i, src ->
                val dst = File(apkDir, if (i == 0) "base.apk" else src.name)
                src.inputStream().use { input ->
                    dst.outputStream().use { out ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            onProgress(done.toFloat() / total)
                            ensureActive()
                        }
                    }
                }
                // Android 14 throws SecurityException when a writable dex/apk is loaded.
                dst.setReadOnly()
            }

            val data = store.dataDir(id)
            listOf("files", "cache", "code_cache", "databases", "shared_prefs").forEach {
                File(data, it).mkdirs()
            }

            ai.loadIcon(pm).toBitmap(192, 192).let { bmp ->
                store.iconFile(id).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }

            val baseLabel = ai.loadLabel(pm).toString()
            val sameApp = existing.count { it.pkg == pkg }
            VineClone(
                id = id,
                pkg = pkg,
                label = if (sameApp == 0) baseLabel else "$baseLabel ${sameApp + 1}",
                versionName = pi.versionName ?: "",
                versionCode = PackageInfoCompat.getLongVersionCode(pi),
                sizeBytes = total,
                splits = files.size - 1,
                createdAt = System.currentTimeMillis(),
            )
        } catch (e: Throwable) {
            store.delete(id)
            throw e
        }
    }

    /** Re-copies the installed app's files into an existing clone and keeps its data. */
    suspend fun refresh(
        ctx: Context,
        store: VineStore,
        clone: VineClone,
        onProgress: (Float) -> Unit,
    ): VineClone = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val ai = try {
            pm.getApplicationInfo(clone.pkg, 0)
        } catch (e: Exception) {
            throw VineException(VineError.FAILED, e)
        }
        val pi = pm.getPackageInfo(clone.pkg, 0)
        val files = (listOf(ai.sourceDir) + (ai.splitSourceDirs?.toList() ?: emptyList())).map { File(it) }
        val total = files.sumOf { it.length() }.coerceAtLeast(1L)
        if (store.root.usableSpace < total + 64L * 1024 * 1024) throw VineException(VineError.SPACE)

        val staging = File(store.cloneDir(clone.id), "apk_new")
        staging.deleteRecursively()
        staging.mkdirs()
        try {
            var done = 0L
            val buf = ByteArray(256 * 1024)
            files.forEachIndexed { i, src ->
                val dst = File(staging, if (i == 0) "base.apk" else src.name)
                src.inputStream().use { input ->
                    dst.outputStream().use { out ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            onProgress(done.toFloat() / total)
                            ensureActive()
                        }
                    }
                }
                dst.setReadOnly()
            }
            store.apkDir(clone.id).deleteRecursively()
            File(store.cloneDir(clone.id), "lib").deleteRecursively()
            if (!staging.renameTo(store.apkDir(clone.id))) throw VineException(VineError.FAILED)
        } catch (e: Throwable) {
            staging.deleteRecursively()
            throw e
        }
        clone.copy(
            versionName = pi.versionName ?: "",
            versionCode = PackageInfoCompat.getLongVersionCode(pi),
            sizeBytes = total,
            splits = files.size - 1,
        )
    }
}

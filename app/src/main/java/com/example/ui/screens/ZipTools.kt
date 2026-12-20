package com.example.ui.screens

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** True for a regular file whose name ends in .zip. */
internal fun File.isZipFile(): Boolean = isFile && extension.equals("zip", ignoreCase = true)

/**
 * Packs files and folders (recursively) into [target]. Folder structure is kept, empty folders too.
 * A half-written archive is removed if anything goes wrong.
 */
internal fun zipItems(items: List<File>, target: File) {
    try {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(target))).use { zos ->
            val buffer = ByteArray(64 * 1024)
            val targetPath = target.canonicalPath

            fun add(file: File, entryName: String, depth: Int) {
                if (depth > 40 || file.canonicalPath == targetPath) return // loops / the archive itself
                if (file.isDirectory) {
                    val kids = file.listFiles().orEmpty()
                    if (kids.isEmpty()) {
                        zos.putNextEntry(ZipEntry("$entryName/"))
                        zos.closeEntry()
                    }
                    kids.forEach { add(it, "$entryName/${it.name}", depth + 1) }
                } else if (file.canRead()) {
                    zos.putNextEntry(ZipEntry(entryName).apply { time = file.lastModified() })
                    BufferedInputStream(FileInputStream(file)).use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            zos.write(buffer, 0, n)
                        }
                    }
                    zos.closeEntry()
                }
            }
            items.forEach { add(it, it.name, 0) }
        }
    } catch (e: Exception) {
        target.delete()
        throw e
    }
}

/**
 * Extracts [zip] into [destDir] (created if needed) and returns how many files were written.
 *
 * - Entries that would land outside [destDir] ("zip slip", e.g. ../../x) abort the extraction.
 * - An existing file is never overwritten: the new one gets " (1)", " (2)"... in its name.
 */
internal fun unzipTo(zip: File, destDir: File): Int {
    destDir.mkdirs()
    val root = destDir.canonicalFile
    var written = 0
    ZipInputStream(BufferedInputStream(FileInputStream(zip))).use { zis ->
        val buffer = ByteArray(64 * 1024)
        var entry: ZipEntry? = zis.nextEntry
        while (entry != null) {
            val name = entry.name.replace('\\', '/')
            val out = File(root, name).canonicalFile
            if (out.path != root.path && !out.path.startsWith(root.path + File.separator)) {
                throw SecurityException("The archive contains an unsafe path")
            }
            if (entry.isDirectory) {
                out.mkdirs()
            } else {
                out.parentFile?.mkdirs()
                val target = if (out.exists()) freeSibling(out) else out
                BufferedOutputStream(FileOutputStream(target)).use { os ->
                    while (true) {
                        val n = zis.read(buffer)
                        if (n < 0) break
                        os.write(buffer, 0, n)
                    }
                }
                if (entry.time > 0) target.setLastModified(entry.time)
                written++
            }
            zis.closeEntry()
            entry = zis.nextEntry
        }
    }
    return written
}

private fun freeSibling(file: File): File {
    val dir = file.parentFile ?: return file
    val base = file.name.substringBeforeLast('.', file.name)
    val ext = file.name.substringAfterLast('.', "")
    var n = 1
    var candidate = file
    while (candidate.exists()) {
        candidate = File(dir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext")
        n++
    }
    return candidate
}

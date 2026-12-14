package com.example.vine.runtime

import android.os.Build
import android.os.Process
import com.example.vine.VineClone
import com.example.vine.VineStore
import java.io.File
import java.util.zip.ZipFile

/** Extracts the native libraries of a clone for the one ABI this (64-bit or 32-bit) process can run. */
object VineNative {
    class Result(val abi: String?, val dir: File, val count: Int, val needed: Set<String>)

    fun prepare(store: VineStore, clone: VineClone, apks: List<File>): Result {
        val libDir = File(store.cloneDir(clone.id), "lib")
        val present = linkedSetOf<String>()
        apks.forEach { apk ->
            ZipFile(apk).use { zip ->
                zip.entries().asSequence().forEach { e ->
                    if (!e.isDirectory && e.name.startsWith("lib/") && e.name.endsWith(".so")) {
                        present += e.name.split('/')[1]
                    }
                }
            }
        }
        if (present.isEmpty()) return Result(null, libDir, 0, emptySet())

        val usable = if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS
        val abi = usable.firstOrNull { it in present } ?: return Result(null, libDir, 0, present)

        val marker = File(libDir, ".done_$abi")
        if (marker.exists()) return Result(abi, libDir, libDir.listFiles { f -> f.name.endsWith(".so") }?.size ?: 0, present)

        libDir.deleteRecursively()
        libDir.mkdirs()
        var n = 0
        val prefix = "lib/$abi/"
        apks.forEach { apk ->
            ZipFile(apk).use { zip ->
                zip.entries().asSequence()
                    .filter { !it.isDirectory && it.name.startsWith(prefix) && it.name.endsWith(".so") }
                    .forEach { e ->
                        // File(name).name strips any path tricks inside the zip entry
                        val dst = File(libDir, File(e.name).name)
                        zip.getInputStream(e).use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
                        // Android 14 wants loaded native code to be read-only
                        dst.setReadOnly()
                        n++
                    }
            }
        }
        marker.createNewFile()
        return Result(abi, libDir, n, present)
    }
}

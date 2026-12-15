package com.example.vine

import android.graphics.Bitmap
import android.os.Build
import org.json.JSONObject

/** One cloned app living inside Vine. Its APK(s) and private data sit under filesDir/vine/clones/<id>. */
data class VineClone(
    val id: String,
    val pkg: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val splits: Int,
    val createdAt: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pkg", pkg)
        .put("label", label)
        .put("versionName", versionName)
        .put("versionCode", versionCode)
        .put("sizeBytes", sizeBytes)
        .put("splits", splits)
        .put("createdAt", createdAt)

    companion object {
        fun fromJson(o: JSONObject) = VineClone(
            id = o.getString("id"),
            pkg = o.getString("pkg"),
            label = o.getString("label"),
            versionName = o.optString("versionName", ""),
            versionCode = o.optLong("versionCode", 0L),
            sizeBytes = o.optLong("sizeBytes", 0L),
            splits = o.optInt("splits", 0),
            createdAt = o.optLong("createdAt", 0L),
        )
    }
}

/** An app on the phone that can be picked for cloning. */
data class InstalledApp(val pkg: String, val label: String, val icon: Bitmap)

enum class VineError { SPACE, FAILED, BUSY }

class VineException(val error: VineError, cause: Throwable? = null) : Exception(error.name, cause)

object VineEngine {
    /** Vine's runtime targets Android 14 (API 34) first. Higher versions are added in a later phase. */
    const val TARGET_SDK = 34
    /** Built and tested on Android 14. Newer versions are allowed to try, but are untested. */
    val runtimeSupported: Boolean get() = Build.VERSION.SDK_INT >= TARGET_SDK
}

package com.example.vine.runtime

import android.util.Log
import java.lang.reflect.InvocationTargetException

/** The stages Vine goes through to load a clone. Order matters, the UI shows one icon per stage. */
enum class ProbeId { BYPASS, LIBS, MANIFEST, CLASSES, RESOURCES, APP }

data class ProbeStep(val id: ProbeId, val ok: Boolean, val detail: String)

data class ProbeReport(val steps: List<ProbeStep>) {
    val ok: Boolean get() = steps.isNotEmpty() && steps.all { it.ok }

    fun text(label: String): String = buildString {
        append("Vine probe: ").append(label).append('\n')
        ProbeId.values().forEach { id ->
            val s = steps.firstOrNull { it.id == id }
            append(id.name).append(": ")
            append(if (s == null) "not run" else if (s.ok) "ok  ${s.detail}" else "FAILED  ${s.detail}")
            append('\n')
        }
    }
}

internal fun Throwable.brief(maxLines: Int = 8): String {
    var t: Throwable = this
    while (t is InvocationTargetException && t.cause != null) t = t.cause!!
    return Log.getStackTraceString(t).lineSequence().take(maxLines).joinToString("\n")
}

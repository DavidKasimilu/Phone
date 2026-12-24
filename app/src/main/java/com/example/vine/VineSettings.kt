package com.example.vine

import java.io.File
import java.util.Properties

/** Per-clone choices. orientation: 0 app decides, 1 portrait, 2 landscape. Applied the next time a screen opens. */
data class CloneSettings(
    val orientation: Int = 0,
    val fullscreen: Boolean = false,
    val keepAwake: Boolean = false,
    val engine2: Boolean = true,
    val ownTask: Boolean = false,
)

object VineSettings {
    private fun file(store: VineStore, id: String) = File(store.cloneDir(id), "settings.properties")

    fun load(store: VineStore, id: String): CloneSettings = try {
        val f = file(store, id)
        if (!f.exists()) CloneSettings() else {
            val p = Properties()
            f.inputStream().use { p.load(it) }
            CloneSettings(
                orientation = p.getProperty("orientation", "0").toIntOrNull() ?: 0,
                fullscreen = p.getProperty("fullscreen", "0") == "1",
                keepAwake = p.getProperty("keepAwake", "0") == "1",
                // Stored as the opt-out, so clones saved while engine 1 was the default move to engine 2
                engine2 = p.getProperty("classic", "0") != "1",
                ownTask = p.getProperty("ownTask", "0") == "1",
            )
        }
    } catch (_: Exception) {
        CloneSettings()
    }

    fun save(store: VineStore, id: String, s: CloneSettings) {
        try {
            val p = Properties()
            p.setProperty("orientation", s.orientation.toString())
            p.setProperty("fullscreen", if (s.fullscreen) "1" else "0")
            p.setProperty("keepAwake", if (s.keepAwake) "1" else "0")
            p.setProperty("classic", if (s.engine2) "0" else "1")
            p.setProperty("ownTask", if (s.ownTask) "1" else "0")
            file(store, id).outputStream().use { p.store(it, null) }
        } catch (_: Exception) {
        }
    }
}

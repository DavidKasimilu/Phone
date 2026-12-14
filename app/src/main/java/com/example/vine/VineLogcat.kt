package com.example.vine

/**
 * The Phone app and its clone processes share one Android user id, so the Phone app may read the
 * clone processes' log lines. Keeps only the lines that explain a death (errors, fatal signals).
 */
object VineLogcat {
    private val line = Regex("""^\S+\s+\S+\s+\d+\s+\d+\s+([VDIWEF])\s+(\S.*?):""")

    private fun keep(l: String): Boolean {
        val m = line.find(l) ?: return false
        val level = m.groupValues[1]
        val tag = m.groupValues[2]
        return level == "F" || level == "E" || l.contains("Fatal signal") || l.contains("SIGSEGV") ||
            tag == "Vine" || tag == "libc" || tag == "DEBUG" || tag == "AndroidRuntime"
    }

    fun recent(): String = try {
        val p = ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", "3000").redirectErrorStream(true).start()
        val kept = ArrayDeque<String>()
        val reader = Thread {
            try {
                p.inputStream.bufferedReader().forEachLine { l ->
                    if (keep(l)) synchronized(kept) {
                        kept.addLast(l.take(300))
                        if (kept.size > 80) kept.removeFirst()
                    }
                }
            } catch (_: Throwable) {
            }
        }
        reader.start()
        reader.join(4000)
        if (reader.isAlive) p.destroy()
        val text = synchronized(kept) { kept.joinToString("\n") }
        if (text.isBlank()) "" else "== logcat (errors and fatal signals, last lines)\n$text"
    } catch (t: Throwable) {
        ""
    }
}

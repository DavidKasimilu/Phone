package com.example.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class BrowserShortcut(val id: String, val title: String, val url: String) {
    val host: String
        get() = try {
            Uri.parse(url).host?.removePrefix("www.").orEmpty()
        } catch (_: Exception) {
            ""
        }

    /** The site's own logo (its favicon), as a PNG the image loader can show. */
    val logoUrl: String
        get() = "https://www.google.com/s2/favicons?domain=$host&sz=128"
}

/** Sites the user pinned to the browser home screen. */
object BrowserShortcuts {
    private const val PREFS = "xeno_browser_shortcuts"
    private const val KEY = "list"

    fun load(context: Context): List<BrowserShortcut> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val url = o.optString("url")
                if (url.isBlank()) null else BrowserShortcut(o.optString("id", UUID.randomUUID().toString()), o.optString("title"), url)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(context: Context, list: List<BrowserShortcut>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("title", it.title).put("url", it.url)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    /** "example.com", "www.example.com/page" or a full address all become a proper https address. */
    fun normalizeUrl(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty() || text.contains(' ')) return null
        val withScheme = if (text.startsWith("http://") || text.startsWith("https://")) text else "https://$text"
        val host = try { Uri.parse(withScheme).host } catch (_: Exception) { null }
        return if (host.isNullOrBlank() || !host.contains('.')) null else withScheme
    }

    fun isSaved(list: List<BrowserShortcut>, url: String): Boolean {
        val host = try { Uri.parse(url).host?.removePrefix("www.") } catch (_: Exception) { null }
        return host != null && list.any { it.host == host }
    }

    /** Adds a shortcut (one per site). Returns the new list, or the same list if the site is already there. */
    fun add(context: Context, title: String, url: String): List<BrowserShortcut> {
        val current = load(context)
        if (isSaved(current, url)) return current
        val item = BrowserShortcut(UUID.randomUUID().toString(), title.trim(), url)
        val next = current + item.copy(title = item.title.ifBlank { item.host })
        save(context, next)
        return next
    }

    fun remove(context: Context, id: String): List<BrowserShortcut> {
        val next = load(context).filterNot { it.id == id }
        save(context, next)
        return next
    }
}

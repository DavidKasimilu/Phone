package com.example.vine.runtime

import android.content.res.AssetManager
import android.content.res.XmlResourceParser
import org.xmlpull.v1.XmlPullParser
import java.io.File

/** Reads the clone's own AndroidManifest.xml, so it does not depend on the original app being installed. */
object VineManifest {
    private const val NS = "http://schemas.android.com/apk/res/android"

    /** Class name of the screen that opens when the app icon is tapped (alias already resolved). */
    fun launcher(apk: File, pkg: String): String? {
        val am = try {
            AssetManager::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        } catch (t: Throwable) {
            return null
        }
        try {
            val cookie = AssetManager::class.java.getDeclaredMethod("addAssetPath", String::class.java)
                .apply { isAccessible = true }.invoke(am, apk.path) as Int
            if (cookie == 0) return null
            val p = am.openXmlResourceParser(cookie, "AndroidManifest.xml")
            try {
                return parse(p, pkg)
            } finally {
                p.close()
            }
        } catch (t: Throwable) {
            return null
        } finally {
            try {
                am.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun parse(p: XmlResourceParser, pkg: String): String? {
        var name: String? = null
        var target: String? = null
        var inActivity = false
        var main = false
        var launcher = false
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "activity", "activity-alias" -> {
                        inActivity = true
                        name = p.getAttributeValue(NS, "name")
                        target = p.getAttributeValue(NS, "targetActivity")
                        main = false
                        launcher = false
                    }
                    "intent-filter" -> {
                        main = false
                        launcher = false
                    }
                    "action" -> if (inActivity && p.getAttributeValue(NS, "name") == "android.intent.action.MAIN") main = true
                    "category" -> if (inActivity && p.getAttributeValue(NS, "name") == "android.intent.category.LAUNCHER") launcher = true
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "intent-filter" -> if (inActivity && main && launcher) return resolve(target ?: name, pkg)
                    "activity", "activity-alias" -> inActivity = false
                }
            }
            ev = p.next()
        }
        return null
    }

    private fun resolve(n: String?, pkg: String): String? = when {
        n == null -> null
        n.startsWith(".") -> pkg + n
        n.contains('.') -> n
        else -> "$pkg.$n"
    }
}

package com.example.vine.runtime

import android.app.Notification
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log

/**
 * A clone's notification is posted under the Phone app's name, but its icons and custom layouts
 * are numbers that only mean something inside the clone's apk. The system cannot load them and
 * stops the app for posting a bad notification. They are replaced before the notification leaves.
 */
class VineNotifications {

    /** Changes any notification found among the arguments of a notification service call. */
    fun clean(args: Array<Any?>) {
        for (a in args) if (a is Notification) clean(a)
    }

    private fun clean(n: Notification) {
        try {
            if (foreign(n.smallIcon)) {
                set(n, "mSmallIcon", Icon.createWithResource("android", android.R.drawable.stat_notify_chat))
                @Suppress("DEPRECATION")
                run { n.icon = android.R.drawable.stat_notify_chat }
            }
            if (foreign(n.getLargeIcon())) {
                set(n, "mLargeIcon", null)
                @Suppress("DEPRECATION")
                run { n.largeIcon = null }
            }
            @Suppress("DEPRECATION")
            run {
                n.contentView = null
                n.bigContentView = null
                n.headsUpContentView = null
                n.tickerView = null
            }
            n.actions?.forEach { action ->
                if (foreign(action.getIcon())) {
                    set(action, "mIcon", null)
                    @Suppress("DEPRECATION")
                    run { action.icon = 0 }
                }
            }
            n.publicVersion?.let { clean(it) }
        } catch (t: Throwable) {
            Log.w("Vine", "notification not cleaned", t)
        }
    }

    /** True for an icon that points into an apk the system cannot read on the clone's behalf. */
    private fun foreign(icon: Icon?): Boolean {
        if (icon == null) return false
        // Older versions cannot tell what an icon holds, so it is replaced to be safe
        if (Build.VERSION.SDK_INT < 28) return true
        // Phone app name plus a clone resource number is as unreadable as the clone's own name
        return icon.type == Icon.TYPE_RESOURCE && icon.resPackage != "android"
    }

    private fun set(target: Any, field: String, value: Any?) {
        target.javaClass.getDeclaredField(field).apply { isAccessible = true }.set(target, value)
    }
}

package com.example.vine.runtime

import android.content.Intent
import android.content.pm.ActivityInfo

/** Turns a clone's launch flags and launch mode into flags for its placeholder activity. */
object VineFlags {
    class Plan(val flags: Int, val finishOthers: Boolean)

    fun plan(asked: Int, launchMode: Int, ownTask: Boolean, fromActivity: Boolean, exact: Boolean): Plan {
        // The stub intent carries no data, so there is nothing to grant
        var f = asked and (
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            ).inv()

        // singleTop / singleTask / singleInstance become flags
        if (launchMode == ActivityInfo.LAUNCH_SINGLE_TOP) f = f or Intent.FLAG_ACTIVITY_SINGLE_TOP
        if (launchMode == ActivityInfo.LAUNCH_SINGLE_TASK || launchMode == ActivityInfo.LAUNCH_SINGLE_INSTANCE) {
            f = f or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        var finishOthers = false
        // Sharing the Phone app's task: stay in it, and clear only the clone's own screens
        if (!ownTask && fromActivity) {
            finishOthers = f and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0
            f = f and (
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or
                    Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT
                ).inv()
        }

        if (!exact) {
            f = f and (
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                ).inv()
        }
        return Plan(f, finishOthers)
    }
}

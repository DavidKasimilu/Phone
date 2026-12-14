package com.example.vine

import android.content.Context
import android.content.Intent
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object VineScanner {
    /** Every app with a launcher icon, except the Phone app itself. */
    suspend fun launchableApps(ctx: Context): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(main, 0)
            .asSequence()
            .map { it.activityInfo }
            .filter { it.packageName != ctx.packageName }
            .distinctBy { it.packageName }
            .mapNotNull { ai ->
                runCatching {
                    InstalledApp(
                        pkg = ai.packageName,
                        label = ai.loadLabel(pm).toString(),
                        icon = ai.loadIcon(pm).toBitmap(128, 128),
                    )
                }.getOrNull()
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }
}

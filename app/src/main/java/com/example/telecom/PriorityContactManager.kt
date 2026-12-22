package com.example.telecom

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/** Small leftovers still in use: placeholder-name filter and the battery exemption helpers. */
object PriorityContactManager {
    /** Hides the placeholder "Priority VIP" names that older builds saved to the phone. */
    fun isSyntheticPriorityName(name: String?): Boolean =
        name?.trim()?.removePrefix("★")?.trim()?.startsWith("Priority VIP", ignoreCase = true) == true

    fun isBatteryOptimizationIgnored(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true

    @Suppress("BatteryLife")
    fun createBatteryOptimizationExemptionIntent(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        } else {
            Intent(Settings.ACTION_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

package com.example.util

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** A single user alarm. [days] uses Calendar.SUNDAY..Calendar.SATURDAY (1..7); empty = one-time. */
data class XenoAlarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val days: Set<Int> = emptySet(),
    val label: String = "",
    val enabled: Boolean = true,
    val vibrate: Boolean = true,
    /** Triggers at or before this time are skipped ("Dismiss" on an upcoming repeating alarm). */
    val skipBefore: Long = 0L
)

object AlarmStore {
    private const val PREFS = "xeno_alarms"
    private const val KEY = "alarms_v1"

    fun load(context: Context): List<XenoAlarm> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                val daysArr = o.optJSONArray("days") ?: JSONArray()
                XenoAlarm(
                    id = o.getInt("id"),
                    hour = o.getInt("hour"),
                    minute = o.getInt("minute"),
                    days = (0 until daysArr.length()).map { daysArr.getInt(it) }.toSet(),
                    label = o.optString("label", ""),
                    enabled = o.optBoolean("enabled", true),
                    vibrate = o.optBoolean("vibrate", true),
                    skipBefore = o.optLong("skipBefore", 0L)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(context: Context, alarms: List<XenoAlarm>) {
        val arr = JSONArray()
        alarms.forEach { a ->
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("hour", a.hour)
                    .put("minute", a.minute)
                    .put("days", JSONArray(a.days.toList()))
                    .put("label", a.label)
                    .put("enabled", a.enabled)
                    .put("vibrate", a.vibrate)
                    .put("skipBefore", a.skipBefore)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun newId(): Int = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
}

object AlarmScheduler {
    const val ACTION_FIRE = "com.example.alarm.FIRE"
    const val ACTION_DISMISS = "com.example.alarm.DISMISS"
    const val EXTRA_ID = "alarm_id"

    /** Next time this alarm should ring after [now], or null if it is off. */
    fun nextTrigger(alarm: XenoAlarm, now: Long = System.currentTimeMillis()): Long? {
        if (!alarm.enabled) return null
        val threshold = maxOf(now, alarm.skipBefore)
        for (offset in 0..8) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = now
                add(Calendar.DAY_OF_YEAR, offset)
                set(Calendar.HOUR_OF_DAY, alarm.hour)
                set(Calendar.MINUTE, alarm.minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val dayOk = alarm.days.isEmpty() || cal.get(Calendar.DAY_OF_WEEK) in alarm.days
            if (dayOk && cal.timeInMillis > threshold) return cal.timeInMillis
        }
        return null
    }

    private fun pending(context: Context, id: Int, action: String = ACTION_FIRE): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_ID, id)
        }
        return PendingIntent.getBroadcast(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(context: Context, alarm: XenoAlarm) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = nextTrigger(alarm)
        if (triggerAt == null) {
            am.cancel(pending(context, alarm.id))
            return
        }
        val showIntent = PendingIntent.getActivity(
            context,
            alarm.id,
            Intent(context, com.example.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // setAlarmClock is exempt from Doze and needs no exact-alarm permission
        am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showIntent), pending(context, alarm.id))
    }

    fun cancel(context: Context, alarm: XenoAlarm) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(context, alarm.id))
    }

    fun rescheduleAll(context: Context) {
        AlarmStore.load(context).forEach { schedule(context, it) }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, -1)
        if (id == -1) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (intent.action == AlarmScheduler.ACTION_DISMISS) {
            nm.cancel(id)
            return
        }

        val alarms = AlarmStore.load(context)
        val alarm = alarms.firstOrNull { it.id == id } ?: return
        if (!alarm.enabled) return

        ensureChannels(context, nm)

        val openApp = PendingIntent.getActivity(
            context, id,
            Intent(context, com.example.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val dismiss = PendingIntent.getBroadcast(
            context, id + 1,
            Intent(context, AlarmReceiver::class.java).apply {
                action = AlarmScheduler.ACTION_DISMISS
                putExtra(AlarmScheduler.EXTRA_ID, id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = alarm.label.ifBlank { "Alarm" }
        val timeText = String.format("%02d:%02d", alarm.hour, alarm.minute)
        val channelId = if (alarm.vibrate) CHANNEL_VIBRATE else CHANNEL_SILENT_VIBRATION

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
                .setPriority(Notification.PRIORITY_MAX)
                .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                .apply { if (alarm.vibrate) setVibrate(longArrayOf(0, 600, 400, 600, 400)) }
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(timeText)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(openApp)
            .setFullScreenIntent(openApp, true)
            .setAutoCancel(true)
            .setOngoing(false)
            .addAction(Notification.Action.Builder(null, "Dismiss", dismiss).build())
            .build()
        // Keep ringing until the user reacts
        notification.flags = notification.flags or Notification.FLAG_INSISTENT
        try {
            nm.notify(id, notification)
        } catch (_: SecurityException) {
            // Notification permission not granted
        }

        // One-time alarms switch off after ringing; repeating ones are re-armed
        val updated = alarms.map {
            if (it.id != id) it
            else if (it.days.isEmpty()) it.copy(enabled = false)
            else it.copy(skipBefore = 0L)
        }
        AlarmStore.save(context, updated)
        updated.firstOrNull { it.id == id }?.let { AlarmScheduler.schedule(context, it) }
    }

    private fun ensureChannels(context: Context, nm: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if (nm.getNotificationChannel(CHANNEL_VIBRATE) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_VIBRATE, "Alarms (vibrate)", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(sound, attrs)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 600, 400, 600, 400)
                    setBypassDnd(true)
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_SILENT_VIBRATION) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_SILENT_VIBRATION, "Alarms (sound only)", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(sound, attrs)
                    enableVibration(false)
                    setBypassDnd(true)
                }
            )
        }
    }

    companion object {
        const val CHANNEL_VIBRATE = "xeno_alarm_vibrate"
        const val CHANNEL_SILENT_VIBRATION = "xeno_alarm_sound_only"
    }
}

/** Re-arms every enabled alarm after a reboot or app update. */
class AlarmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            AlarmScheduler.rescheduleAll(context)
        }
    }
}

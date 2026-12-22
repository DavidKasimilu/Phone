package com.example.telecom

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps an "Ongoing call" notification with an End call button while a call is up. */
object OngoingCallNotifier {
    private const val CHANNEL = "xeno_ongoing_call"
    private const val ID = 8890
    private var started = false
    private var showing = false

    private data class State(val phase: CallPhase, val name: String, val since: Long?)

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            OngoingCallHelper.sessionFlow
                .map { s -> State(s.phase, s.contactName?.takeIf { it.isNotBlank() } ?: s.phoneNumber, s.connectedAtMillis) }
                .distinctUntilChanged()
                .collect { update(app, it) }
        }
    }

    private fun update(context: Context, state: State) {
        val manager = NotificationManagerCompat.from(context)
        val live = state.phase == CallPhase.OUTGOING_DIALING ||
            state.phase == CallPhase.ACTIVE || state.phase == CallPhase.HOLDING
        try {
            if (!live) {
                // Only cancel what this process posted
                if (showing) manager.cancel(ID)
                showing = false
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(CHANNEL, "Ongoing call", NotificationManager.IMPORTANCE_LOW)
                )
            }
            val open = PendingIntent.getActivity(
                context, ID,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val end = PendingIntent.getBroadcast(
                context, ID + 1,
                Intent(context, XenoNotificationActionReceiver::class.java)
                    .setAction(XenoNotificationActionReceiver.ACTION_END_ONGOING_CALL),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val status = when (state.phase) {
                CallPhase.OUTGOING_DIALING -> "Calling…"
                CallPhase.HOLDING -> "On hold"
                else -> "Ongoing call"
            }
            val builder = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.sym_action_call)
                .setContentTitle(state.name.ifBlank { "Phone call" })
                .setContentText(status)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "End call", end)
            if (state.phase == CallPhase.ACTIVE && state.since != null) {
                builder.setWhen(state.since).setUsesChronometer(true)
            } else {
                builder.setShowWhen(false)
            }
            manager.notify(ID, builder.build())
            showing = true
        } catch (_: SecurityException) {
        }
    }
}

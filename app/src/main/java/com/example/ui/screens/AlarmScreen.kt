package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.util.AlarmScheduler
import com.example.util.AlarmStore
import com.example.util.XenoAlarm
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class PickerMode { NEW, EDIT }

private val AlarmCardOn = Color(0xFFD4D4D4)
private val AlarmCardOff = Color(0xFF2A2A2A)
private val DayInitials = listOf("S", "M", "T", "W", "T", "F", "S")
private val DayShort = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

private fun formatTime(hour: Int, minute: Int) = String.format(Locale.US, "%02d:%02d", hour, minute)

/** "Today", "Tomorrow" or a short date for a trigger time. */
private fun relativeDay(triggerAt: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = triggerAt }
    fun dayKey(c: Calendar) = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    val tomorrow = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
    return when (dayKey(target)) {
        dayKey(now) -> "Today"
        dayKey(tomorrow) -> "Tomorrow"
        else -> SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(triggerAt))
    }
}

private fun scheduleSummary(alarm: XenoAlarm): String {
    val base = when {
        alarm.days.isEmpty() -> AlarmScheduler.nextTrigger(alarm.copy(enabled = true, skipBefore = 0L))
            ?.let { relativeDay(it) } ?: "Today"
        alarm.days.size == 7 -> "Every day"
        else -> (Calendar.SUNDAY..Calendar.SATURDAY)
            .filter { it in alarm.days }
            .joinToString(", ") { DayShort[it - 1] }
    }
    return if (alarm.label.isBlank()) base else "${alarm.label}, $base"
}

@Composable
fun AlarmScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    UtilityTheme {
        AlarmContent(onClose = onClose, modifier = modifier)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmContent(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var alarms by remember { mutableStateOf(AlarmStore.load(context).sortedBy { it.hour * 60 + it.minute }) }
    var editing by remember { mutableStateOf<XenoAlarm?>(null) }
    var picker by remember { mutableStateOf<PickerMode?>(null) }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun persist(list: List<XenoAlarm>) {
        val sorted = list.sortedBy { it.hour * 60 + it.minute }
        alarms = sorted
        AlarmStore.save(context, sorted)
        sorted.forEach { AlarmScheduler.schedule(context, it) }
    }

    Box(
        modifier = modifier
            .background(UtilityBg)
            .testTag("alarm_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
        ) {
            UtilityTopBar(title = "Alarms", onBack = onClose)

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (alarms.isEmpty()) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AlarmOff,
                            contentDescription = null,
                            tint = Color(0xFFB0B0B0),
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No Alarms", color = Color(0xFFD0D0D0), fontSize = 24.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(alarms, key = { it.id }) { alarm ->
                            AlarmCard(
                                alarm = alarm,
                                onClick = { editing = alarm },
                                onToggle = { on ->
                                    persist(alarms.map {
                                        if (it.id == alarm.id) it.copy(enabled = on, skipBefore = 0L) else it
                                    })
                                    if (on) requestNotificationPermissionIfNeeded()
                                },
                                onDismissUpcoming = {
                                    val next = AlarmScheduler.nextTrigger(alarm)
                                    persist(alarms.map {
                                        when {
                                            it.id != alarm.id -> it
                                            it.days.isEmpty() -> it.copy(enabled = false)
                                            else -> it.copy(skipBefore = next ?: 0L)
                                        }
                                    })
                                }
                            )
                        }
                    }
                }

                FloatingActionButton(
                    onClick = { picker = PickerMode.NEW },
                    containerColor = Color(0xFF9A9A9A),
                    contentColor = Color(0xFF111111),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(20.dp)
                        .size(72.dp)
                        .testTag("alarm_add_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add alarm", modifier = Modifier.size(32.dp))
                }
            }
        }
    }

    // ---- Time picker (24h dial) ----
    val currentPicker = picker
    if (currentPicker != null) {
        val now = Calendar.getInstance()
        val initialHour = if (currentPicker == PickerMode.EDIT) editing?.hour ?: now.get(Calendar.HOUR_OF_DAY) else now.get(Calendar.HOUR_OF_DAY)
        val initialMinute = if (currentPicker == PickerMode.EDIT) editing?.minute ?: now.get(Calendar.MINUTE) else now.get(Calendar.MINUTE)
        val timeState = rememberTimePickerState(
            initialHour = initialHour,
            initialMinute = initialMinute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { picker = null },
            title = { Text("Select time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    val mode = picker
                    picker = null
                    if (mode == PickerMode.NEW) {
                        val created = XenoAlarm(
                            id = AlarmStore.newId(),
                            hour = timeState.hour,
                            minute = timeState.minute
                        )
                        persist(alarms + created)
                        editing = created
                        requestNotificationPermissionIfNeeded()
                    } else {
                        editing = editing?.copy(hour = timeState.hour, minute = timeState.minute)
                    }
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { picker = null }) { Text("Cancel") }
            },
            containerColor = Color(0xFF2B2B2B)
        )
    }

    // ---- Edit sheet ----
    val draft = editing
    if (draft != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { editing = null },
            sheetState = sheetState,
            containerColor = Color(0xFF1E1E1E)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatTime(draft.hour, draft.minute),
                        color = Color(0xFFD0D0D0),
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Light,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { picker = PickerMode.EDIT },
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF3A3A3A))
                    ) {
                        Text("Edit", color = Color(0xFFE6E6E6), fontSize = 16.sp)
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (day in Calendar.SUNDAY..Calendar.SATURDAY) {
                        val selected = day in draft.days
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) Color(0xFFA8C7FA) else Color(0xFF0F0F0F))
                                .clickable {
                                    editing = draft.copy(
                                        days = if (selected) draft.days - day else draft.days + day
                                    )
                                }
                        ) {
                            Text(
                                text = DayInitials[day - 1],
                                color = if (selected) Color(0xFF062E6F) else Color(0xFFE6E6E6),
                                fontSize = 16.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val upcoming = AlarmScheduler.nextTrigger(draft.copy(enabled = true, skipBefore = 0L))
                Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    Text("Upcoming alarm", color = Color(0xFFD0D0D0), fontSize = 16.sp)
                    Text(
                        text = if (upcoming != null) relativeDay(upcoming) else "—",
                        color = Color(0xFFD0D0D0),
                        fontSize = 16.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Alarm name
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF2A2A2A))
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Label, contentDescription = null, tint = Color(0xFFD0D0D0))
                    TextField(
                        value = draft.label,
                        onValueChange = { editing = draft.copy(label = it.take(40)) },
                        placeholder = { Text("Alarm name") },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Vibrate
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF2A2A2A))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Vibration, contentDescription = null, tint = Color(0xFFD0D0D0))
                    Text(
                        text = "Vibrate",
                        color = Color(0xFFE6E6E6),
                        fontSize = 16.sp,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 16.dp)
                    )
                    Switch(
                        checked = draft.vibrate,
                        onCheckedChange = { editing = draft.copy(vibrate = it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF111111),
                            checkedTrackColor = Color.White,
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = Color(0xFFB0B0B0),
                            uncheckedTrackColor = Color(0xFF3A3A3A),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            AlarmScheduler.cancel(context, draft)
                            persist(alarms.filterNot { it.id == draft.id })
                            editing = null
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF2A2A2A))
                    ) {
                        Text("Delete", color = Color(0xFFF2B8B5), fontSize = 16.sp)
                    }
                    TextButton(
                        onClick = {
                            val saved = draft.copy(enabled = true, skipBefore = 0L)
                            val exists = alarms.any { it.id == saved.id }
                            persist(if (exists) alarms.map { if (it.id == saved.id) saved else it } else alarms + saved)
                            editing = null
                            requestNotificationPermissionIfNeeded()
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.White)
                    ) {
                        Text("Save", color = Color(0xFF111111), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AlarmCard(
    alarm: XenoAlarm,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDismissUpcoming: () -> Unit
) {
    val bg = if (alarm.enabled) AlarmCardOn else AlarmCardOff
    val fg = if (alarm.enabled) Color(0xFF111111) else Color(0xFFB0B0B0)

    val upcoming = AlarmScheduler.nextTrigger(alarm)
    val showDismiss = alarm.enabled && upcoming != null &&
        upcoming - System.currentTimeMillis() in 0..(2L * 60L * 60L * 1000L)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .testTag("alarm_card_${alarm.id}")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = scheduleSummary(alarm),
                color = fg,
                fontSize = 16.sp,
                modifier = Modifier.weight(1f)
            )
            if (showDismiss) {
                Text(
                    text = "Dismiss",
                    color = fg,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismissUpcoming)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatTime(alarm.hour, alarm.minute),
                color = fg,
                fontSize = 52.sp,
                fontWeight = FontWeight.Normal,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = alarm.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Color(0xFF1B1B1B),
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = Color(0xFF9A9A9A),
                    uncheckedTrackColor = Color(0xFF3A3A3A),
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
    }
}

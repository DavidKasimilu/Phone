package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import androidx.compose.material3.MaterialTheme

// ---------------------------------------------------------------------------------------------
// Data
// ---------------------------------------------------------------------------------------------

/** Dates are stored as yyyyMMdd integers. */
private data class CalEvent(val id: Long, val title: String, val date: Int)

private const val CAL_PREFS = "xeno_calendar"
private const val CAL_EVENTS_KEY = "events_v1"

private fun loadEvents(context: android.content.Context): List<CalEvent> {
    val raw = context.getSharedPreferences(CAL_PREFS, android.content.Context.MODE_PRIVATE)
        .getString(CAL_EVENTS_KEY, null) ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            CalEvent(o.getLong("id"), o.getString("title"), o.getInt("date"))
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveEvents(context: android.content.Context, events: List<CalEvent>) {
    val arr = JSONArray()
    events.forEach { arr.put(JSONObject().put("id", it.id).put("title", it.title).put("date", it.date)) }
    context.getSharedPreferences(CAL_PREFS, android.content.Context.MODE_PRIVATE)
        .edit().putString(CAL_EVENTS_KEY, arr.toString()).apply()
}

private fun keyOf(year: Int, month0: Int, day: Int): Int = year * 10000 + (month0 + 1) * 100 + day
private fun keyOf(c: Calendar): Int = keyOf(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
private fun calendarOf(key: Int): Calendar = Calendar.getInstance().apply {
    clear()
    set(key / 10000, (key / 100) % 100 - 1, key % 100)
}

/** Easter Sunday (Anonymous Gregorian algorithm) as month0/day. */
private fun easter(year: Int): Pair<Int, Int> {
    val a = year % 19
    val b = year / 100
    val c = year % 100
    val d = b / 4
    val e = b % 4
    val f = (b + 8) / 25
    val g = (b - f + 1) / 3
    val h = (19 * a + b - d - g + 15) % 30
    val i = c / 4
    val k = c % 4
    val l = (32 + 2 * e + 2 * i - h - k) % 7
    val m = (a + 11 * h + 22 * l) / 451
    val month = (h + l - 7 * m + 114) / 31
    val day = (h + l - 7 * m + 114) % 31 + 1
    return Pair(month - 1, day)
}

/** Public holidays and observances for Kenya (fixed-date ones plus Easter-based ones). */
private fun holidaysFor(year: Int): Map<Int, String> {
    val map = LinkedHashMap<Int, String>()
    map[keyOf(year, 0, 1)] = "New Year's Day"
    map[keyOf(year, 4, 1)] = "Labour Day"
    map[keyOf(year, 5, 1)] = "Madaraka Day"
    map[keyOf(year, 9, 10)] = "Mazingira Day"
    map[keyOf(year, 9, 20)] = "Mashujaa Day"
    map[keyOf(year, 11, 12)] = "Jamhuri Day"
    map[keyOf(year, 11, 24)] = "Christmas Eve"
    map[keyOf(year, 11, 25)] = "Christmas Day"
    map[keyOf(year, 11, 26)] = "Boxing Day"
    map[keyOf(year, 11, 31)] = "New Year's Eve"
    val (em, ed) = easter(year)
    val sunday = Calendar.getInstance().apply { clear(); set(year, em, ed) }
    val goodFriday = (sunday.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -2) }
    val easterMonday = (sunday.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
    map[keyOf(goodFriday)] = "Good Friday"
    map[keyOf(sunday)] = "Easter Sunday"
    map[keyOf(easterMonday)] = "Easter Monday"
    return map
}

private val HolidayColor = Color(0xFF3F9E8F)
private val EventColor = Color(0xFF4F7FD9)
private val WeekdayNames = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

// ---------------------------------------------------------------------------------------------
// UI
// ---------------------------------------------------------------------------------------------

@Composable
fun CalendarScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    UtilityTheme {
        CalendarContent(onClose = onClose, modifier = modifier)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarContent(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val todayCal = remember { Calendar.getInstance() }
    val todayKey = keyOf(todayCal)

    var year by remember { mutableStateOf(todayCal.get(Calendar.YEAR)) }
    var month by remember { mutableStateOf(todayCal.get(Calendar.MONTH)) }
    var events by remember { mutableStateOf(loadEvents(context)) }
    var selectedKey by remember { mutableStateOf<Int?>(null) }
    var addForKey by remember { mutableStateOf<Int?>(null) }

    fun shiftMonth(delta: Int) {
        val c = Calendar.getInstance().apply {
            clear()
            set(year, month, 1)
            add(Calendar.MONTH, delta)
        }
        year = c.get(Calendar.YEAR)
        month = c.get(Calendar.MONTH)
    }

    fun persist(list: List<CalEvent>) {
        events = list
        saveEvents(context, list)
    }

    // Holidays for the visible month's surrounding years (grid can spill into neighbours)
    val holidays = remember(year) {
        holidaysFor(year - 1) + holidaysFor(year) + holidaysFor(year + 1)
    }

    val monthTitle = remember(year, month) {
        val c = Calendar.getInstance().apply { clear(); set(year, month, 1) }
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(c.time)
    }

    var dragTotal by remember { mutableStateOf(0f) }

    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .testTag("calendar_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 900.dp)
                .fillMaxSize()
        ) {
            UtilityTopBar(
                title = monthTitle,
                onBack = onClose,
                actions = {
                    IconButton(onClick = { shiftMonth(-1) }) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous month", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = { shiftMonth(1) }) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = "Next month", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    // Jump to today
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(start = 4.dp, end = 8.dp)
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(10.dp))
                            .clickable {
                                year = todayCal.get(Calendar.YEAR)
                                month = todayCal.get(Calendar.MONTH)
                                selectedKey = null
                            }
                            .testTag("calendar_today_button")
                    ) {
                        Text(
                            text = todayCal.get(Calendar.DAY_OF_MONTH).toString(),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            )

            // Weekday header
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                WeekdayNames.forEachIndexed { idx, name ->
                    val isToday = idx + 1 == todayCal.get(Calendar.DAY_OF_WEEK) &&
                        year == todayCal.get(Calendar.YEAR) && month == todayCal.get(Calendar.MONTH)
                    Text(
                        text = name,
                        color = if (isToday) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp)
                    )
                }
            }

            // Month grid
            val firstOfMonth = Calendar.getInstance().apply { clear(); set(year, month, 1) }
            val leading = firstOfMonth.get(Calendar.DAY_OF_WEEK) - 1
            val daysInMonth = firstOfMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
            val rows = (leading + daysInMonth + 6) / 7
            val gridStart = (firstOfMonth.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -leading) }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .pointerInput(year, month) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragTotal = 0f },
                            onDragEnd = {
                                if (dragTotal > 120f) shiftMonth(-1)
                                else if (dragTotal < -120f) shiftMonth(1)
                                dragTotal = 0f
                            },
                            onDragCancel = { dragTotal = 0f },
                            onHorizontalDrag = { _, amount -> dragTotal += amount }
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (row in 0 until rows) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (col in 0 until 7) {
                            val cell = (gridStart.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, row * 7 + col) }
                            val key = keyOf(cell)
                            val inMonth = cell.get(Calendar.MONTH) == month
                            val chips = buildList<Pair<String, Boolean>> {
                                holidays[key]?.let { add(Pair(it, true)) }
                                events.filter { it.date == key }.forEach { add(Pair(it.title, false)) }
                            }
                            DayCell(
                                day = cell.get(Calendar.DAY_OF_MONTH),
                                inMonth = inMonth,
                                isToday = key == todayKey,
                                chips = chips,
                                onClick = { selectedKey = key },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        FloatingActionButton(
            onClick = { addForKey = selectedKey ?: todayKey },
            containerColor = MaterialTheme.colorScheme.onSurface,
            contentColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("calendar_add_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Add event", modifier = Modifier.size(30.dp))
        }
    }

    // ---- Day details ----
    val sel = selectedKey
    if (sel != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { selectedKey = null },
            sheetState = sheetState,
            containerColor = Color(0xFF1E1E1E)
        ) {
            val dayEvents = events.filter { it.date == sel }
            val holiday = holidays[sel] ?: holidaysFor(sel / 10000)[sel]
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(calendarOf(sel).time),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(14.dp))
                if (holiday == null && dayEvents.isEmpty()) {
                    Text("No events", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                if (holiday != null) {
                    EventRow(title = holiday, color = HolidayColor, onDelete = null)
                }
                dayEvents.forEach { ev ->
                    EventRow(
                        title = ev.title,
                        color = EventColor,
                        onDelete = { persist(events.filterNot { it.id == ev.id }) }
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                TextButton(
                    onClick = { addForKey = sel },
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Add event", color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }

    // ---- Add event dialog ----
    val addKey = addForKey
    if (addKey != null) {
        AddEventDialog(
            initialKey = addKey,
            onDismiss = { addForKey = null },
            onSave = { title, key ->
                persist(events + CalEvent(System.currentTimeMillis(), title, key))
                addForKey = null
                year = key / 10000
                month = (key / 100) % 100 - 1
            }
        )
    }
}

@Composable
private fun EventRow(title: String, color: Color, onDelete: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp)
        )
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete event", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun DayCell(
    day: Int,
    inMonth: Boolean,
    isToday: Boolean,
    chips: List<Pair<String, Boolean>>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .background(if (inMonth) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerLowest)
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (isToday) Color.White else Color.Transparent)
        ) {
            Text(
                text = day.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    isToday -> MaterialTheme.colorScheme.surface
                    inMonth -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        chips.take(2).forEach { (title, isHoliday) ->
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isHoliday) HolidayColor else EventColor)
                    .padding(horizontal = 3.dp, vertical = 1.dp)
            )
        }
        if (chips.size > 2) {
            Text(
                text = "+${chips.size - 2}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddEventDialog(
    initialKey: Int,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var dateKey by remember { mutableStateOf(initialKey) }
    var showPicker by remember { mutableStateOf(false) }

    com.example.ui.components.XenoDialog(
        onDismissRequest = onDismiss,
        title = { Text("New event") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(60) },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calendar_event_title")
                )
                Spacer(modifier = Modifier.height(14.dp))
                TextButton(onClick = { showPicker = true }) {
                    Text(
                        text = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(calendarOf(dateKey).time)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onSave(title.trim(), dateKey) }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = Color(0xFF2B2B2B)
    )

    if (showPicker) {
        val utc = TimeZone.getTimeZone("UTC")
        val initialMillis = Calendar.getInstance(utc).apply {
            clear()
            set(dateKey / 10000, (dateKey / 100) % 100 - 1, dateKey % 100)
        }.timeInMillis
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val c = Calendar.getInstance(utc).apply { timeInMillis = millis }
                        dateKey = keyOf(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
                    }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

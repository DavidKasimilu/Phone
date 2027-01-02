package com.example.ui.screens

import com.example.ui.theme.Spacing
import com.example.ui.theme.Sizing
import androidx.compose.foundation.lazy.itemsIndexed
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.models.ContactItem
import com.example.telecom.SimCardInfo
import com.example.telecom.TelecomHelper
import com.example.ui.components.SimSelectionDialog

data class DialpadKey(val digit: Char, val letters: String, val hasVoicemail: Boolean = false)

private val DIALPAD_KEYS = listOf(
    DialpadKey('1', "", hasVoicemail = true),
    DialpadKey('2', "ABC"),
    DialpadKey('3', "DEF"),
    DialpadKey('4', "GHI"),
    DialpadKey('5', "JKL"),
    DialpadKey('6', "MNO"),
    DialpadKey('7', "PQRS"),
    DialpadKey('8', "TUV"),
    DialpadKey('9', "WXYZ"),
    DialpadKey('*', ""),
    DialpadKey('0', "+"),
    DialpadKey('#', "")
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeypadScreen(
    digits: String,
    onDigitClick: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSettingsClick: () -> Unit,
    contacts: List<ContactItem>,
    onStartSms: (String, String?) -> Unit,
    onStartCall: (String, String?) -> Unit,
    onStartCallWithSim: (String, String?, SimCardInfo?) -> Unit = { num, name, _ -> onStartCall(num, name) },
    modifier: Modifier = Modifier,
    lastDialedNumber: String? = null,
    onFillNumber: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("xeno_telecom_prefs", Context.MODE_PRIVATE) }
    var selectedSimSlot by remember { mutableStateOf(prefs.getInt("preferred_sim_slot", 0)) }
    var selectedSimName by remember { mutableStateOf(prefs.getString("preferred_sim_name", "SIM 1") ?: "SIM 1") }
    var showSimSelectionModal by remember { mutableStateOf(false) }
    var callNumberTarget by remember { mutableStateOf<String?>(null) }
    var callNameTarget by remember { mutableStateOf<String?>(null) }
    var availableSims by remember { mutableStateOf<List<SimCardInfo>>(emptyList()) }

    fun triggerVibration() {
        try {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(20)
            }
        } catch (_: Exception) {}
    }

    // Each contact's numbers reduced to digits once per contact list, not on every key press
    val searchable = remember(contacts) {
        lazy {
            contacts.map { contact ->
                contact to (listOf(contact.primaryNumber) + contact.allNumbers)
                    .map { number -> number.filter { it.isDigit() } }
            }
        }
    }

    // Filter contacts for the "Suggested" section
    val suggestedContacts = remember(digits, contacts) {
        if (digits.isBlank()) {
            contacts.take(2)
        } else {
            val clean = digits.filter { it.isDigit() }
            searchable.value.asSequence()
                .filter { (contact, numbers) ->
                    contact.displayName.contains(digits, ignoreCase = true) ||
                        numbers.any { it.contains(clean) }
                }
                .map { it.first }
                .take(2)
                .toList()
        }
    }

    fun initiateCall(number: String, name: String? = null) {
        val clean = number.trim()
        if (clean.isBlank()) return
        val isUssd = TelecomHelper.isUssdCode(clean)
        val sims = TelecomHelper.getAvailableSimCards(context)
        
        // When dialing USSD or standard call with multiple SIMs, prompt SIM selection if not chosen
        if (sims.size > 1 && callNumberTarget == null) {
            availableSims = sims
            callNumberTarget = clean
            callNameTarget = name
            return
        }

        // Single SIM or already selected
        val defaultSim = sims.firstOrNull()
        onStartCallWithSim(clean, name, defaultSim)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("keypad_screen")
    ) {
        // Upper section: Suggested contacts
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Text(
                text = "Suggested",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Normal,
                modifier = Modifier.padding(start = 22.dp, top = 4.dp, bottom = 6.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                itemsIndexed(
                    items = suggestedContacts,
                    key = { _, c -> "sugg_${c.id}_${c.primaryNumber}" }
                ) { index, contact ->
                    val outer = 24.dp
                    val inner = Spacing.xs
                    val last = index == suggestedContacts.lastIndex
                    val shape = RoundedCornerShape(
                        topStart = if (index == 0) outer else inner,
                        topEnd = if (index == 0) outer else inner,
                        bottomStart = if (last) outer else inner,
                        bottomEnd = if (last) outer else inner
                    )
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.screenEdge)
                            .clip(shape)
                            .clickable { initiateCall(contact.primaryNumber, contact.displayName) },
                        shape = shape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = Spacing.lg, end = Spacing.xs, top = Spacing.sm, bottom = Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                        ) {
                            com.example.ui.components.PhotoAvatar(
                                name = contact.displayName,
                                size = Sizing.avatarMd,
                                background = com.example.ui.components.CallUi.avatarColor(contact.displayName),
                                letterColor = Color(0xFFFFF8F5),
                                fontSize = MaterialTheme.typography.titleLarge.fontSize,
                                photoUri = contact.photoUri
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Mobile • ${contact.primaryNumber}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { initiateCall(contact.primaryNumber, contact.displayName) },
                                modifier = Modifier.size(Sizing.minTouch)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Call,
                                    contentDescription = "Call ${contact.displayName}",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(Sizing.iconMd)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Lower Keypad Container (Screenshot 6 Layout)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Digits Display and Top-Right Backspace Key
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (digits.isBlank()) "" else digits,
                        fontSize = if (digits.length > 12) 26.sp else 34.sp,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 48.dp)
                            .testTag("dialpad_digits_display")
                    )

                    if (digits.isNotEmpty()) {
                        // Tap deletes one digit, long press clears everything
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(44.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .combinedClickable(
                                    onClick = { triggerVibration(); onBackspace() },
                                    onLongClick = { triggerVibration(); onClear() }
                                )
                                .testTag("dialpad_backspace"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Backspace,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // 3x4 Dialpad Grid of Oval / Rounded Buttons
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (row in 0..3) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            for (col in 0..2) {
                                val key = DIALPAD_KEYS[row * 3 + col]
                                DialpadPillButton(
                                    key = key,
                                    onClick = {
                                        triggerVibration()
                                        onDigitClick(key.digit)
                                    },
                                    onLongClick = {
                                        if (key.digit == '0') {
                                            triggerVibration()
                                            onDigitClick('+')
                                        } else if (key.digit == '1') {
                                            triggerVibration()
                                            initiateCall("123", "Voicemail")
                                        }
                                    },
                                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Bottom Call Button: Wide Green Pill (Screenshot 6)
                Surface(
                    modifier = Modifier
                        .width(94.dp)
                        .height(55.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .clickable {
                            triggerVibration()
                            if (digits.isNotBlank()) initiateCall(digits)
                            else lastDialedNumber?.let(onFillNumber) // redial: first tap fills it in
                        }
                        .testTag("dialpad_call_button"),
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xFF5BB974)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = "Call",
                            tint = Color(0xFF10281A),
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Call",
                            fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color(0xFF10281A)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    // SIM Selection Dialog for Calls & USSD code dialing
    callNumberTarget?.let { num ->
        SimSelectionDialog(
            phoneNumber = num,
            simCards = availableSims,
            onSimSelected = { sim ->
                callNumberTarget = null
                selectedSimSlot = sim.subscriptionId
                val label = if (sim.carrierName.length > 12) "SIM ${sim.subscriptionId + 1}" else sim.carrierName
                selectedSimName = label
                prefs.edit()
                    .putInt("preferred_sim_slot", sim.subscriptionId)
                    .putString("preferred_sim_name", label)
                    .apply()
                onStartCallWithSim(num, callNameTarget, sim)
            },
            onDismiss = { callNumberTarget = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialpadPillButton(
    key: DialpadKey,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(63.dp)
            .clip(RoundedCornerShape(32.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("dialpad_key_${key.digit}"),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = key.digit.toString(),
                fontSize = 32.sp,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 34.sp
            )
            if (key.hasVoicemail) {
                Icon(
                    imageVector = Icons.Filled.Voicemail,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            } else if (key.letters.isNotEmpty()) {
                Text(
                    text = key.letters,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }
}

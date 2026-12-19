package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Person
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import com.example.telecom.XenoNotificationListenerService
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.NotificationsNone
import com.example.ui.viewmodel.WhatsAppCallState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.models.DeviceNotification
import com.example.data.models.SmsThread
import com.example.ui.components.ContactAvatar
import com.example.ui.components.QuickTogglesPanel
import com.example.ui.viewmodel.MessagesSubTab
import kotlinx.coroutines.launch
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.defaultMinSize
import com.example.ui.components.EmptyState
import com.example.ui.components.XenoSearchBar
import com.example.ui.theme.Sizing
import com.example.ui.theme.Spacing
import com.example.ui.theme.xenoColors

@Composable
fun MessagesScreen(
    threads: List<SmsThread>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onOpenThread: (SmsThread) -> Unit,
    onDeleteThread: (SmsThread) -> Unit,
    onStartNewChat: () -> Unit,
    subTab: MessagesSubTab = MessagesSubTab.SMS,
    onSubTabChange: (MessagesSubTab) -> Unit = {},
    notifications: List<DeviceNotification> = emptyList(),
    hasNotificationAccess: Boolean = false,
    onRequestNotificationAccess: () -> Unit = {},
    onDismissNotification: (String) -> Unit = {},
    onClearAllNotifications: () -> Unit = {},
    onAddSampleAlerts: () -> Unit = {},
    onSimulateAlert: (String) -> Unit = {},
    onOpenAppDetailsSettings: () -> Unit = {},
    onSimulateSms: () -> Unit = {},
    onSimulateCall: () -> Unit = {},
    onReplyNotification: (DeviceNotification, String) -> Unit = { _, _ -> },
    onOpenSettings: () -> Unit = {},
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    var selectedThreadIds by remember { mutableStateOf(setOf<Long>()) }
    val isSelectionMode = selectedThreadIds.isNotEmpty()
    var showSearchField by remember { mutableStateOf(false) }
    var showProfileDrawer by remember { mutableStateOf(false) }
    val messagesContext = androidx.compose.ui.platform.LocalContext.current
    androidx.activity.compose.BackHandler(enabled = showProfileDrawer) { showProfileDrawer = false }

    val filteredThreads = remember(threads, searchQuery) {
        val uniqueThreads = threads.distinctBy { it.threadId.takeIf { id -> id != 0L } ?: it.address }
        if (searchQuery.isBlank()) uniqueThreads
        else {
            val q = searchQuery.trim().lowercase()
            uniqueThreads.filter {
                it.displayName.lowercase().contains(q) ||
                    it.address.contains(q) ||
                    it.snippet.lowercase().contains(q)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: selection bar, or the shared search bar with the profile button
            if (isSelectionMode) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.screenEdge, vertical = Spacing.sm)
                        .height(Sizing.searchBarHeight),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { selectedThreadIds = emptySet() },
                            modifier = Modifier.size(Sizing.minTouch)
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                        }
                        Text(
                            text = "${selectedThreadIds.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                selectedThreadIds.forEach { id ->
                                    val thread = threads.find { it.threadId == id }
                                    thread?.let { onDeleteThread(it) }
                                }
                                selectedThreadIds = emptySet()
                            },
                            modifier = Modifier.size(Sizing.minTouch)
                        ) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete selected",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            } else {
                XenoSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    placeholder = "Search conversations",
                    inputTestTag = "search_sms_input",
                    modifier = Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.sm),
                    trailing = {
                        if (searchQuery.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(Sizing.minTouch)
                                    .clip(CircleShape)
                                    .clickable { showProfileDrawer = true }
                                    .testTag("messages_profile_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(Sizing.avatarSm)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                        .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Person,
                                        contentDescription = "Profile and settings",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(Sizing.iconMd - 2.dp)
                                    )
                                }
                            }
                        }
                    }
                )
            }

            if (filteredThreads.isEmpty()) {
                EmptyState(
                    icon = Icons.Filled.Message,
                    title = if (searchQuery.isBlank()) "No conversations yet" else "No matching messages",
                    subtitle = if (searchQuery.isBlank()) "Tap Start chat to message someone." else "Check the spelling or try a number.",
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentPadding = PaddingValues(start = 0.dp, end = 0.dp, top = 14.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    itemsIndexed(
                        items = filteredThreads,
                        key = { _, thread -> "sms_thread_${thread.threadId}_${thread.address}" },
                        contentType = { _, _ -> "sms_thread_row" }
                    ) { _, thread ->
                        val isSelected = thread.threadId in selectedThreadIds
                        SmsThreadItem(
                            thread = thread,
                            isSelected = isSelected,
                            onToggleSelection = {
                                selectedThreadIds = if (isSelected) {
                                    selectedThreadIds - thread.threadId
                                } else {
                                    selectedThreadIds + thread.threadId
                                }
                            },
                            onClick = {
                                if (isSelectionMode) {
                                    selectedThreadIds = if (isSelected) {
                                        selectedThreadIds - thread.threadId
                                    } else {
                                        selectedThreadIds + thread.threadId
                                    }
                                } else {
                                    onOpenThread(thread)
                                }
                            }
                        )
                    }
                }
            }
        }

        // Profile drawer (Google Messages): settings, help
        if (showProfileDrawer) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
                    .clickable { showProfileDrawer = false }
            )
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 24.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(vertical = 12.dp)
                    .testTag("messages_profile_drawer")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(3.dp, MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Column {
                        Text("Messages", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "${threads.size} conversations",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                MessagesDrawerItem(Icons.Filled.Settings, "Messages settings") {
                    showProfileDrawer = false
                    onOpenSettings()
                }
                MessagesDrawerItem(Icons.Filled.Help, "Help & feedback") {
                    showProfileDrawer = false
                    try {
                        messagesContext.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://support.google.com/messages")
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {}
                }
            }
        }

        // Start Chat FAB
        androidx.compose.material3.ExtendedFloatingActionButton(
            onClick = onStartNewChat,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(Spacing.xl)
                .testTag("start_chat_fab"),
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Icon(
                imageVector = Icons.Filled.Edit,
                contentDescription = "Start new chat"
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(10.dp))
            Text(text = "Start chat", fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun AppAlertsDrawerOverlay(
    isOpen: Boolean,
    onCloseDrawer: () -> Unit,
    notifications: List<DeviceNotification>,
    hasNotificationAccess: Boolean,
    onRequestNotificationAccess: () -> Unit,
    onDismissNotification: (String) -> Unit,
    onClearAllNotifications: () -> Unit,
    onAddSampleAlerts: () -> Unit = {},
    onSimulateAlert: (String) -> Unit = {},
    onOpenAppDetailsSettings: () -> Unit = {},
    onSimulateSms: () -> Unit = {},
    onSimulateCall: () -> Unit = {},
    incomingWhatsAppCall: WhatsAppCallState? = null,
    onAcceptWhatsAppCall: (WhatsAppCallState) -> Unit = {},
    onDeclineWhatsAppCall: () -> Unit = {},
    onStopFloatingApp: (() -> Unit)? = null,
    onSpeedBoost: () -> Unit = {},
    shape: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(0.dp),
    modifier: Modifier = Modifier
) {
    val postNotificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {}

    AnimatedVisibility(
        visible = isOpen,
        enter = slideInVertically(
            initialOffsetY = { fullHeight -> -fullHeight },
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ) + fadeIn(),
        exit = slideOutVertically(
            targetOffsetY = { fullHeight -> -fullHeight },
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium
            )
        ) + fadeOut(),
        modifier = modifier.fillMaxSize()
    ) {
        BackHandler(enabled = isOpen) {
            onCloseDrawer()
        }

        // Opens collapsed (a few tiles); swiping down again, or the arrow, shows every tile and the brightness bar
        var togglesExpanded by remember { mutableStateOf(false) }
        val expandedNow by androidx.compose.runtime.rememberUpdatedState(togglesExpanded)

        val drawerNestedScrollConnection = remember(onCloseDrawer) {
            object : NestedScrollConnection {
                var accumulatedUpDrag = 0f
                var accumulatedDownDrag = 0f

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    if (available.y < -8f) {
                        accumulatedUpDrag += kotlin.math.abs(available.y)
                        if (accumulatedUpDrag > 60f) {
                            onCloseDrawer()
                            accumulatedUpDrag = 0f
                        }
                    } else if (available.y > 0f) {
                        accumulatedUpDrag = 0f
                    }
                    // Pulling down while already at the top of the list expands the toggles
                    if (available.y > 8f && !expandedNow) {
                        accumulatedDownDrag += available.y
                        if (accumulatedDownDrag > 70f) {
                            togglesExpanded = true
                            accumulatedDownDrag = 0f
                        }
                    } else if (available.y < 0f) {
                        accumulatedDownDrag = 0f
                    }
                    return Offset.Zero
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    var totalDy = 0f
                    detectVerticalDragGestures(
                        onDragStart = { totalDy = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            totalDy += dragAmount
                            if (totalDy < -50f) {
                                onCloseDrawer()
                            } else if (totalDy > 70f && !expandedNow) {
                                togglesExpanded = true
                                totalDy = 0f
                            }
                        }
                    )
                }
                .testTag("app_alerts_drawer_overlay"),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = shape
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Drawer Body with swipe-up-to-dismiss support
                DeviceNotificationsWindow(
                    notifications = notifications,
                    hasNotificationAccess = hasNotificationAccess,
                    onRequestNotificationAccess = onRequestNotificationAccess,
                    onRequestPostNotification = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            postNotificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onDismissNotification = onDismissNotification,
                    onClearAll = onClearAllNotifications,
                    onOpenAppDetailsSettings = onOpenAppDetailsSettings,
                    onSimulateSms = onSimulateSms,
                    onSimulateCall = onSimulateCall,
                    incomingWhatsAppCall = incomingWhatsAppCall,
                    onAcceptWhatsAppCall = onAcceptWhatsAppCall,
                    onDeclineWhatsAppCall = onDeclineWhatsAppCall,
                    onCloseDrawer = onCloseDrawer,
                    togglesExpanded = togglesExpanded,
                    onTogglesExpandedChange = { togglesExpanded = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .nestedScroll(drawerNestedScrollConnection)
                )
            }
        }
    }
}

@Composable
fun DeviceNotificationsWindow(
    notifications: List<DeviceNotification>,
    hasNotificationAccess: Boolean,
    onRequestNotificationAccess: () -> Unit,
    onRequestPostNotification: () -> Unit,
    onDismissNotification: (String) -> Unit,
    onClearAll: () -> Unit,
    onAddSampleAlerts: () -> Unit = {},
    onSimulateAlert: (String) -> Unit = {},
    onOpenAppDetailsSettings: () -> Unit = {},
    onSimulateSms: () -> Unit = {},
    onSimulateCall: () -> Unit = {},
    incomingWhatsAppCall: WhatsAppCallState? = null,
    onAcceptWhatsAppCall: (WhatsAppCallState) -> Unit = {},
    onDeclineWhatsAppCall: () -> Unit = {},
    onCloseDrawer: (() -> Unit)? = null,
    togglesExpanded: Boolean = false,
    onTogglesExpandedChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val showScrollToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 1 }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .testTag("device_notifications_window")
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("notifications_scroll_container"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            incomingWhatsAppCall?.let { whatsappCall ->
                item(key = "incoming_whatsapp_call_banner") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("incoming_whatsapp_call_card"),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.xenoColors.whatsapp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Phone,
                                        contentDescription = "WhatsApp Call",
                                        tint = Color.White
                                    )
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Incoming WhatsApp ${if (whatsappCall.isVideo) "Video" else "Voice"} Call",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = whatsappCall.callerName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = whatsappCall.callerNumber,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.7f)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Button(
                                    onClick = onDeclineWhatsAppCall,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("decline_whatsapp_call_button")
                                ) {
                                    Text("Decline")
                                }
                                Button(
                                    onClick = { onAcceptWhatsAppCall(whatsappCall) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.xenoColors.whatsapp,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("accept_whatsapp_call_button")
                                ) {
                                    Text("Accept")
                                }
                            }
                        }
                    }
                }
            }
            // 1. Quick Toggles
            item(key = "quick_toggles") {
                QuickTogglesPanel(
                    expanded = togglesExpanded,
                    onExpandedChange = onTogglesExpandedChange,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            // Permission Notice / Status Banner
            item(key = "permission_status") {
                if (!hasNotificationAccess) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("notification_permission_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Allow Reading Device Notifications",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Android 14 restricts notification access on sideloaded apps. Follow these simple steps:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Step 1: Tap '1. Attempt Permission' below -> Select Xeno (shows 'Restricted setting').\nStep 2: Tap '2. Open App Info' below -> Tap 3 dots (⋮) top-right or scroll to 'Allow restricted settings' & enter PIN.\nStep 3: Return & toggle ON Xeno in Notification Access!",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onRequestNotificationAccess() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("grant_notification_access_btn"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("1. Attempt Permission")
                                }
                                OutlinedButton(
                                    onClick = { onOpenAppDetailsSettings() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("unlock_restricted_settings_btn"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("2. Open App Info")
                                }
                            }
                        }
                    }
                }
            }

            // Alerts Items or Clean Empty State
            if (notifications.isEmpty() && incomingWhatsAppCall == null) {
                item(key = "empty_state") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No active notifications",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = notifications,
                    key = { index, notif -> "dev_notif_${notif.key}_${notif.postTime}_$index" }
                ) { _, notif ->
                    SwipeableNotificationCard(
                        notification = notif,
                        onDismiss = { onDismissNotification(notif.key) },
                        modifier = Modifier.fillMaxWidth().animateItem()
                    )
                }
                if (notifications.isNotEmpty()) {
                    item(key = "clear_all_footer") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .clickable(onClick = onClearAll)
                                    .padding(horizontal = 28.dp, vertical = 16.dp)
                                    .testTag("clear_all_notifications_button")
                            ) {
                                Text(
                                    text = "Clear all",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating Scroll navigation controls (Scroll to Top / Scroll to Bottom)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 24.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End
        ) {
            AnimatedVisibility(
                visible = showScrollToTop,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 }
            ) {
                FilledTonalButton(
                    onClick = {
                        coroutineScope.launch {
                            listState.animateScrollToItem(0)
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("scroll_to_top_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowUp,
                        contentDescription = "Scroll to top",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Top", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** A notification you can swipe away to either side, like in the system shade. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SwipeableNotificationCard(
    notification: DeviceNotification,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dismissState = androidx.compose.material3.rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (notification.isClearable && value != androidx.compose.material3.SwipeToDismissBoxValue.Settled) {
                onDismiss()
                true
            } else {
                false
            }
        }
    )
    androidx.compose.material3.SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        enableDismissFromStartToEnd = notification.isClearable,
        enableDismissFromEndToStart = notification.isClearable,
        backgroundContent = {}
    ) {
        NotificationCard(
            notification = notification,
            onDismiss = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun NotificationCard(
    notification: DeviceNotification,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appColor = remember(notification.appColorHex) {
        com.example.ui.components.parseHexColor(notification.appColorHex)
    }
    var expanded by remember(notification.key) { mutableStateOf(false) }
    var replyingTo by remember(notification.key) { mutableStateOf<Int?>(null) }
    var replyText by remember(notification.key) { mutableStateOf("") }

    val showActions = notification.actions.isNotEmpty() && (expanded || notification.showsActionsInline)

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("notification_card_${notification.key}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
                .then(
                    if (notification.canOpen) {
                        Modifier.clickable {
                            XenoNotificationListenerService.openNotification(notification.key)
                        }
                    } else {
                        Modifier
                    }
                )
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = appColor.copy(alpha = 0.15f),
                        modifier = Modifier.size(24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Notifications,
                                contentDescription = null,
                                tint = appColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Text(
                        text = notification.appName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = appColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = "• ${notification.formattedTime}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Dropdown arrow: only when there is more to see (full text, lines or buttons)
                if (notification.isExpandable) {
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("notification_expand_${notification.key}")
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (expanded) "Show less" else "Show more",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                if (notification.isClearable) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Dismiss notification",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = notification.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )

            val body = if (expanded) (notification.bigText ?: notification.text) else notification.text
            if (body.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (expanded && notification.lines.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                notification.lines.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 1.dp)
                    )
                }
            }

            if (notification.progressMax > 0 || notification.progressIndeterminate) {
                Spacer(modifier = Modifier.height(8.dp))
                if (notification.progressIndeterminate || notification.progressMax <= 0) {
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = appColor
                    )
                } else {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { (notification.progress.toFloat() / notification.progressMax).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = appColor
                    )
                }
            }

            // The notification's own buttons: Dismiss / Snooze / Mark as read / Reply ...
            if (showActions) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    notification.actions.forEach { action ->
                        androidx.compose.material3.FilledTonalButton(
                            onClick = {
                                if (action.acceptsReply) {
                                    replyingTo = if (replyingTo == action.index) null else action.index
                                } else {
                                    XenoNotificationListenerService.performAction(notification.key, action.index)
                                }
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("notification_action_${notification.key}_${action.index}")
                        ) {
                            Text(action.title, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                    }
                }
            }

            // Inline reply
            val replyAction = notification.actions.firstOrNull { it.index == replyingTo }
            if (replyAction != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    androidx.compose.material3.OutlinedTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        placeholder = { Text(replyAction.replyHint ?: "Reply", style = MaterialTheme.typography.bodySmall) },
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("notification_reply_field_${notification.key}")
                    )
                    IconButton(
                        enabled = replyText.isNotBlank(),
                        onClick = {
                            val ok = XenoNotificationListenerService.sendReply(
                                context, notification.key, replyAction.index, replyText.trim()
                            )
                            if (ok) {
                                replyText = ""
                                replyingTo = null
                            } else {
                                android.widget.Toast.makeText(context, "Couldn't send the reply", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.testTag("notification_reply_send_${notification.key}")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send reply", tint = appColor)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SmsThreadItem(
    thread: SmsThread,
    isSelected: Boolean,
    onToggleSelection: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val unread = !thread.read
    // Pastel avatar palette. Glyphs on these pastels are intentionally constant dark so they
    // stay readable in both light and dark mode.
    val avatarPalette = listOf(
        Color(0xFFFF8BCB), Color(0xFF81C995), Color(0xFFFFA45C),
        Color(0xFF7FD6E8), Color(0xFFFFD666), Color(0xFFC6A0F6)
    )
    val onPastel = MaterialTheme.colorScheme.background
    val avatarColor = avatarPalette[kotlin.math.abs(thread.displayName.hashCode()) % avatarPalette.size]
    val isNumberLike = thread.displayName.firstOrNull()?.let { !it.isLetter() } ?: true

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isSelected) colors.secondaryContainer.copy(alpha = 0.6f) else Color.Transparent)
            // combinedClickable (not raw pointerInput) so TalkBack gets click + long-click actions
            .combinedClickable(onClick = onClick, onLongClick = onToggleSelection)
            .padding(horizontal = Spacing.lg + Spacing.xs, vertical = Spacing.md)
            .testTag("sms_thread_${thread.threadId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(Sizing.avatarLg)
                    .clip(CircleShape)
                    .background(colors.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Check, contentDescription = "Selected", tint = colors.onPrimary)
            }
        } else if (isNumberLike && com.example.ui.components.ContactPhotoRegistry.lookup(thread.displayName) == null) {
            Box(
                modifier = Modifier
                    .size(Sizing.avatarLg)
                    .clip(CircleShape)
                    .background(avatarColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = onPastel,
                    modifier = Modifier.size(30.dp)
                )
            }
        } else {
            com.example.ui.components.PhotoAvatar(
                name = thread.displayName,
                size = Sizing.avatarLg,
                background = avatarColor,
                letterColor = onPastel,
                fontSize = MaterialTheme.typography.headlineSmall.fontSize
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = thread.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = thread.formattedDate,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (unread) colors.onSurface else colors.onSurfaceVariant,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.padding(start = Spacing.sm)
                )
            }
            Spacer(modifier = Modifier.height(Spacing.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = thread.snippet,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (unread) colors.onSurface else colors.onSurfaceVariant,
                    fontWeight = if (unread) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (thread.unreadCount > 0 && !isSelected) {
                    Box(
                        modifier = Modifier
                            .padding(start = Spacing.sm)
                            .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = thread.unreadCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessagesDrawerItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

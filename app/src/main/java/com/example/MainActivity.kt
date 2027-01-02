package com.example

import androidx.compose.ui.graphics.luminance
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import com.example.telecom.TelecomHelper
import com.example.telecom.XenoNotificationListenerService
import com.example.ui.components.GlobalSwipeDownTracker
import com.example.ui.components.InAppNotificationOverlay
import com.example.ui.components.NewChatDialog
import com.example.ui.components.VideoPlayerModal
import com.example.ui.components.WhatsAppCallFloatingOverlay
import com.example.ui.components.AppDrawerFab
import com.example.ui.components.AppDrawerModal
import com.example.ui.components.BrandAppIcon
import com.example.ui.components.DrawerEntry
import com.example.ui.components.DrawerSection
import com.example.ui.components.GlyphAppIcon
import com.example.ui.components.InAppPickerOverlay
import com.example.ui.components.preloadBrandIcons
import com.example.ui.screens.resolveCloneCleanLabel
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Storage
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.AppAlertsDrawerOverlay
import com.example.ui.screens.BrowserHubScreen
import com.example.ui.screens.CallsScreen
import com.example.ui.screens.CameraAppScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.DocsManagerScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.KeypadScreen
import com.example.ui.screens.MessagesScreen
import com.example.ui.screens.MusicPlayerScreen
import com.example.ui.screens.SettingsScreen
import com.example.vine.ui.VineScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.XenoTab
import com.example.ui.viewmodel.XenoViewModel
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import com.example.ui.components.XenoBottomBar
import com.example.ui.screens.AppsScreen
import com.example.ui.theme.Spacing
import com.example.ui.components.AddCloneDialog
import com.example.ui.components.EditCloneDialog
import com.example.ui.components.DrawerMenuItem
import com.example.ui.components.PlusAppIcon

class MainActivity : ComponentActivity() {

    companion object {
        @Volatile
        var isAppInForeground: Boolean = false

        /** The resumed activity, for cards drawn inside the app. */
        var inFront: java.lang.ref.WeakReference<MainActivity>? = null
    }

    private val currentIntentState = mutableStateOf<Intent?>(null)
    private val intentTriggerCounter = mutableIntStateOf(0)

    private fun applyLockScreenAndWakeFlags() {
        // The app itself must never show over the lock screen or wake the display.
        // Incoming calls use IncomingCallActivity for that.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(false)
                setTurnScreenOn(false)
            }
            @Suppress("DEPRECATION")
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } catch (_: Exception) {}
    }

    private fun applyHighRefreshRateAndPerformanceFlags() {
        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val supportedModes = display?.supportedModes
                val maxRefreshMode = supportedModes?.maxByOrNull { it.refreshRate }
                if (maxRefreshMode != null) {
                    window.attributes = window.attributes.apply {
                        preferredDisplayModeId = maxRefreshMode.modeId
                    }
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                window.attributes = window.attributes.apply {
                    preferredRefreshRate = 120f
                }
            }
        } catch (_: Exception) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val processName = android.app.Application.getProcessName()
                if (packageName != processName) {
                    android.webkit.WebView.setDataDirectorySuffix(processName)
                }
            }
        } catch (_: Exception) {}
        applyLockScreenAndWakeFlags()
        applyHighRefreshRateAndPerformanceFlags()
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        currentIntentState.value = intent
        intentTriggerCounter.intValue++

        setContent {
            MyApplicationTheme {
                val viewModel: XenoViewModel = viewModel()
                val activeIntent by currentIntentState
                val triggerTick by intentTriggerCounter
                XenoApp(
                    viewModel = viewModel,
                    initialIntent = activeIntent,
                    intentTriggerTick = triggerTick
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        isAppInForeground = true
    }

    override fun onResume() {
        super.onResume()
        inFront = java.lang.ref.WeakReference(this)
        isAppInForeground = true
        // Back in this app: the floating-app bar has done its job
        com.example.data.FloatingAppLauncher.dismissBar()
    }

    override fun onStop() {
        super.onStop()
        isAppInForeground = false
    }

    private var swipeTouchDownX = 0f
    private var swipeTouchDownY = 0f
    private var swipeTriggeredInGesture = false
    private var swipeIsMultiTouch = false
    private var swipeDisallowedByHorizontalOrUp = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipeTouchDownX = ev.rawX
                swipeTouchDownY = ev.rawY
                swipeTriggeredInGesture = false
                swipeIsMultiTouch = false
                swipeDisallowedByHorizontalOrUp = false
                GlobalSwipeDownTracker.onGestureStart()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                swipeIsMultiTouch = true
            }
            MotionEvent.ACTION_MOVE -> {
                val handled = super.dispatchTouchEvent(ev)
                if (!GlobalSwipeDownTracker.isDrawerOpen &&
                    GlobalSwipeDownTracker.isSwipeEnabled &&
                    !swipeTriggeredInGesture &&
                    !swipeIsMultiTouch
                ) {
                    val dx = ev.rawX - swipeTouchDownX
                    val dy = ev.rawY - swipeTouchDownY
                    val absDx = kotlin.math.abs(dx)
                    val absDy = kotlin.math.abs(dy)
                    val density = resources.displayMetrics.density

                    if (dy < -12f * density || (absDx > 16f * density && absDx > absDy)) {
                        swipeDisallowedByHorizontalOrUp = true
                    }

                    if (!swipeDisallowedByHorizontalOrUp && dy > 0f && dy > absDx * 1.35f) {
                        val screenHeight = window.decorView.height.takeIf { it > 0 }
                            ?: resources.displayMetrics.heightPixels
                        val topQuarterMaxY = screenHeight * 0.25f
                        val topZoneThresholdPx = 36f * density

                        val shouldOpen = swipeTouchDownY <= topQuarterMaxY && dy >= topZoneThresholdPx

                        if (shouldOpen) {
                            swipeTriggeredInGesture = true
                            val cancelEvent = MotionEvent.obtain(ev).apply {
                                action = MotionEvent.ACTION_CANCEL
                            }
                            super.dispatchTouchEvent(cancelEvent)
                            cancelEvent.recycle()
                            GlobalSwipeDownTracker.openDrawer()
                            return true
                        }
                    }
                }
                return handled
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        currentIntentState.value = intent
        intentTriggerCounter.intValue++
    }
}

@Composable
fun XenoApp(
    viewModel: XenoViewModel,
    initialIntent: Intent?,
    intentTriggerTick: Int = 0
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Tablets / unfolded foldables / landscape: side navigation rail + two-pane Messages
    val isWideScreen = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    androidx.compose.runtime.LaunchedEffect(uiState.contacts) {
        com.example.ui.components.ContactPhotoRegistry.update(uiState.contacts)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val callListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val contactListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val messagesListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val galleryGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()

    val activity = context as? Activity
    LaunchedEffect(uiState.preventOverlayApps) {
        activity?.window?.let { win ->
            try {
                win.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } catch (_: Throwable) {}
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    win.setHideOverlayWindows(uiState.preventOverlayApps)
                }
            } catch (_: Throwable) {}
            try {
                win.decorView.filterTouchesWhenObscured = uiState.preventOverlayApps
            } catch (_: Throwable) {}
        }
    }

    // Observe lifecycle to refresh status when returning from settings/role prompts
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.checkDefaultAppStatus()
                viewModel.checkNotificationAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Role request launchers
    // The default phone app question comes before anything else the app asks for.
    // These survive a recreated screen, so the question isn't asked twice.
    var hasPromptedDialer by rememberSaveable { mutableStateOf(false) }
    var dialerPromptDone by rememberSaveable { mutableStateOf(false) }

    val defaultDialerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.checkDefaultAppStatus()
        // The role brings permissions with it, so read again what was out of reach until now
        if (TelecomHelper.isDefaultDialer(context)) viewModel.loadAllData(forceRefresh = true)
        dialerPromptDone = true
    }

    val defaultSmsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.checkDefaultAppStatus()
    }

    LaunchedEffect(Unit) {
        if (hasPromptedDialer) return@LaunchedEffect
        hasPromptedDialer = true
        // Ask the system itself: the screen state has not been filled in yet
        val dialerIntent = if (TelecomHelper.isDefaultDialer(context)) null
        else TelecomHelper.createRequestDefaultDialerIntent(context)
        if (dialerIntent == null) {
            dialerPromptDone = true
        } else {
            try {
                defaultDialerLauncher.launch(dialerIntent)
            } catch (_: Exception) {
                dialerPromptDone = true
            }
        }
    }

    // Runtime permissions launcher
    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.loadAllData()
        viewModel.checkNotificationAccess()
    }

    var hasPromptedPerms by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Defer secondary data loading
        delay(1000)
        viewModel.boostAppPerformanceAndFastLoadHelper()
    }

    // Permissions wait until the default phone app question has been answered
    LaunchedEffect(dialerPromptDone) {
        if (dialerPromptDone && !hasPromptedPerms) {
            hasPromptedPerms = true
            val perms = mutableListOf(
            android.Manifest.permission.CALL_PHONE,
            android.Manifest.permission.READ_PHONE_STATE,
            android.Manifest.permission.READ_CALL_LOG,
            android.Manifest.permission.WRITE_CALL_LOG,
            android.Manifest.permission.READ_CONTACTS,
            android.Manifest.permission.WRITE_CONTACTS,
            android.Manifest.permission.READ_SMS,
            android.Manifest.permission.SEND_SMS,
            android.Manifest.permission.RECEIVE_SMS,
            android.Manifest.permission.RECORD_AUDIO,
            android.Manifest.permission.CAMERA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            perms.add(android.Manifest.permission.READ_PHONE_NUMBERS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(android.Manifest.permission.READ_MEDIA_IMAGES)
            perms.add(android.Manifest.permission.READ_MEDIA_VIDEO)
            perms.add(android.Manifest.permission.READ_MEDIA_AUDIO)
            perms.add(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            perms.add(android.Manifest.permission.READ_EXTERNAL_STORAGE)
            perms.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (Build.VERSION.SDK_INT >= 29) {
            perms.add(android.Manifest.permission.ACCESS_MEDIA_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(android.Manifest.permission.BLUETOOTH_CONNECT)
        }
        val missingPerms = perms.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(context, it) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missingPerms.isNotEmpty()) {
            permissionsLauncher.launch(missingPerms.toTypedArray())
        }
        }
    }

    // Handle intents (incoming calls, SMS reply, tel:, smsto:)
    LaunchedEffect(initialIntent, intentTriggerTick) {
        initialIntent?.let { intent ->
            val hasIncomingCallIntent = intent.hasExtra("incoming_number") ||
                intent.getBooleanExtra("auto_answer", false) ||
                intent.getBooleanExtra("open_full_screen_call", false)
            if (hasIncomingCallIntent) {
                val incomingNumber = intent.getStringExtra("incoming_number")?.takeIf { it.isNotBlank() }
                    ?: intent.getStringExtra(android.telephony.TelephonyManager.EXTRA_INCOMING_NUMBER)?.takeIf { it.isNotBlank() }
                    ?: com.example.telecom.OngoingCallHelper.sessionFlow.value.phoneNumber.takeIf { it.isNotBlank() }
                    ?: "Private Number"
                val callerName = intent.getStringExtra("caller_name")
                val autoAnswer = intent.getBooleanExtra("auto_answer", false)
                intent.removeExtra("incoming_number")
                intent.removeExtra("auto_answer")
                intent.removeExtra("wake_full_screen_call")
                intent.removeExtra("open_full_screen_call")
                if (autoAnswer) {
                    viewModel.answerIncomingCallFromIntent(incomingNumber, callerName)
                } else {
                    viewModel.openFullScreenIncomingCall(incomingNumber, callerName)
                }
                return@LaunchedEffect
            }

            val openTab = intent.getStringExtra("open_tab")
            if (openTab == "MESSAGES") {
                val senderNumber = intent.getStringExtra("sender_number")
                intent.removeExtra("open_tab")
                intent.removeExtra("sender_number")
                viewModel.selectTab(XenoTab.MESSAGES)
                if (!senderNumber.isNullOrBlank()) {
                    viewModel.startChatWithNumber(senderNumber)
                }
                return@LaunchedEffect
            } else if (openTab == "CALLS") {
                intent.removeExtra("open_tab")
                viewModel.selectTab(XenoTab.CALLS)
                intent.getStringExtra("dial_number")?.takeIf { it.isNotBlank() }?.let {
                    intent.removeExtra("dial_number")
                    viewModel.setDialpadDigits(it)
                    viewModel.selectTab(XenoTab.KEYPAD)
                }
            }

            if (intent.getBooleanExtra("open_music_player", false)) {
                intent.removeExtra("open_music_player")
                viewModel.setShowMusicPlayer(true)
            }

            when (intent.action) {
                Intent.ACTION_DIAL, Intent.ACTION_VIEW -> {
                    val scheme = intent.data?.scheme
                    if (scheme == "tel") {
                        val number = intent.data?.schemeSpecificPart ?: ""
                        if (number.isNotBlank()) {
                            viewModel.setDialpadDigits(number)
                            viewModel.selectTab(XenoTab.KEYPAD)
                        }
                    }
                }
                Intent.ACTION_SENDTO, Intent.ACTION_SEND -> {
                    val scheme = intent.data?.scheme
                    if (scheme == "smsto" || scheme == "sms") {
                        val number = intent.data?.schemeSpecificPart ?: ""
                        if (number.isNotBlank()) {
                            viewModel.startChatWithNumber(number)
                        }
                    }
                }
            }
        }
    }

    // Clear user notices silently (removing blue notification snackbar popup completely)
    LaunchedEffect(uiState.userNotice) {
        uiState.userNotice?.let { notice ->
            viewModel.clearUserNotice()
        }
    }

    // Status and navigation bar icons must contrast with the app background
    val lightBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
    androidx.compose.runtime.SideEffect {
        (context as? Activity)?.window?.let { w ->
            val bars = WindowCompat.getInsetsController(w, w.decorView)
            bars.isAppearanceLightStatusBars = lightBars
            bars.isAppearanceLightNavigationBars = lightBars
        }
    }

    // Immersive system bars for video playback
    // Gallery videos now play in their own aspect ratio; the player enters immersive mode itself when its full-screen icon is used
    val isImmersiveVideoActive = uiState.isBrowserFullscreenVideo
    LaunchedEffect(isImmersiveVideoActive) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (isImmersiveVideoActive) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val unreadSmsCount = remember(uiState.smsThreads) {
        uiState.smsThreads.sumOf { it.unreadCount }
    }

    // Back handling for standard navigation stack
    BackHandler {
        if (uiState.activeUtilityApp != null) {
            viewModel.setActiveUtilityApp(null)
        } else if (uiState.showCameraApp) {
            viewModel.setShowCameraApp(false)
        } else if (uiState.activeChatThread != null) {
            viewModel.closeChat()
        } else if (uiState.isAppAlertsDrawerOpen) {
            viewModel.setAppAlertsDrawerOpen(false)
        } else if (uiState.currentTab == XenoTab.BROWSER || uiState.currentTab == XenoTab.CLONE_SPACE) {
            viewModel.selectTab(XenoTab.APPS)
        } else if (uiState.currentTab != XenoTab.CALLS) {
            viewModel.selectTab(XenoTab.CALLS)
        } else {
            (context as? Activity)?.finish()
        }
    }

    val isCloneWebViewOpen = (uiState.currentTab == XenoTab.BROWSER || uiState.currentTab == XenoTab.CLONE_SPACE) &&
        uiState.browserDualTab == com.example.ui.viewmodel.BrowserDualTab.SPACE &&
        uiState.activeSpaceInstance != null &&
        uiState.activeSpaceInstance!!.targetUrl.isNotBlank()
    val isBrowserWebViewOpen = (uiState.currentTab == XenoTab.BROWSER || uiState.currentTab == XenoTab.CLONE_SPACE) &&
        uiState.browserDualTab == com.example.ui.viewmodel.BrowserDualTab.BROWSER &&
        uiState.activeBrowserTab?.url?.isNotBlank() == true

    GlobalSwipeDownTracker.isDrawerOpen = uiState.isAppAlertsDrawerOpen
    GlobalSwipeDownTracker.isSwipeEnabled = !uiState.showNewChatDialog &&
        !uiState.showAddCloneDialog &&
        uiState.selectedCloneForEdit == null &&
        !uiState.showHistoryDialog &&
        !uiState.showTabSwitcher &&
        !uiState.showPasswordManager
    GlobalSwipeDownTracker.isWebViewScreenActive = (isCloneWebViewOpen || isBrowserWebViewOpen) &&
        !uiState.showMediaManager &&
        !uiState.showDocsManager &&
        !uiState.showMusicPlayer &&
        uiState.selectedVideoItem == null &&
        uiState.activeChatThread == null
    GlobalSwipeDownTracker.onOpenDrawer = {
        viewModel.setAppAlertsDrawerOpen(true)
    }

    val rootNestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (kotlin.math.abs(consumed.y) > 0.5f) {
                    GlobalSwipeDownTracker.didComposeChildScroll = true
                }
                return Offset.Zero
            }
        }
    }

    // If there is an active call, show ActiveCallScreen full screen (Screenshots 2 & 4)
    val activeCall = uiState.activeCallState
    if (activeCall != null) {
        ActiveCallScreen(
            phoneNumber = activeCall.phoneNumber,
            contactName = activeCall.contactName,
            isIncoming = activeCall.isIncoming,
            onAcceptCall = { viewModel.answerIncomingCall() },
            onDeclineCall = { viewModel.endCall() },
            onEndCall = { _ -> viewModel.endCall() },
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    val renderCalls: @Composable (Modifier) -> Unit = { m ->
        CallsScreen(
            listState = callListState,
            callLogs = uiState.callLogs,
            favorites = remember(uiState.contacts) { uiState.contacts.filter { it.isFavorite } },
            filter = uiState.callFilter,
            onFilterChange = { viewModel.setCallFilter(it) },
            onDeleteCall = { viewModel.deleteCallLog(it) },
            onClearAll = { viewModel.clearAllCallLogs() },
            onClearMissedCalls = { viewModel.clearMissedCallLogs() },
            onMarkMissedSeen = { viewModel.markMissedCallsAsSeen() },
            onStartSms = { number, name -> viewModel.startChatWithNumber(number, name) },
            onOpenContacts = { viewModel.selectTab(XenoTab.CONTACTS) },
            onStartCall = { number, name -> viewModel.startCall(number = number, name = name) },
            onStartCallWithSim = { number, name, sim -> viewModel.startCall(number = number, name = name, simCard = sim) },
            onWhatsAppCall = { number, name -> viewModel.initiateWhatsAppCall(context, number, name) },
            onSpeedBoost = { viewModel.triggerSpeedBoost() },
            onOpenSettings = { viewModel.selectTab(XenoTab.SETTINGS) },
            modifier = m
        )
    }

    val renderKeypad: @Composable (Modifier) -> Unit = { m ->
        KeypadScreen(
            digits = uiState.dialpadDigits,
            onDigitClick = { viewModel.appendDialpadDigit(it) },
            onBackspace = { viewModel.backspaceDialpad() },
            onClear = { viewModel.clearDialpad() },
            lastDialedNumber = uiState.callLogs.firstOrNull { it.number.isNotBlank() }?.number,
            onFillNumber = { viewModel.setDialpadDigits(it) },
            onSettingsClick = { viewModel.selectTab(XenoTab.CALLS) },
            contacts = uiState.contacts,
            onStartSms = { number, name -> viewModel.startChatWithNumber(number, name) },
            onStartCall = { number, name -> viewModel.startCall(number = number, name = name) },
            onStartCallWithSim = { number, name, sim -> viewModel.startCall(number = number, name = name, simCard = sim) },
            modifier = m
        )
    }

    val renderMessages: @Composable (Modifier) -> Unit = { m ->
        MessagesScreen(
                                        listState = messagesListState,
                                        threads = uiState.smsThreads,
                                        searchQuery = uiState.smsSearchQuery,
                                        onSearchQueryChange = { viewModel.setSmsSearchQuery(it) },
                                        onOpenThread = { viewModel.openChatThread(it) },
                                        onDeleteThread = { viewModel.deleteChatThread(it) },
                                        onStartNewChat = { viewModel.setShowNewChatDialog(true) },
                                        subTab = uiState.messagesSubTab,
                                        onSubTabChange = { viewModel.setMessagesSubTab(it) },
                                        notifications = uiState.deviceNotifications,
                                        hasNotificationAccess = uiState.hasNotificationAccess,
                                        onRequestNotificationAccess = {
                                            XenoNotificationListenerService.openNotificationSettings(context)
                                        },
                                        onDismissNotification = { viewModel.dismissNotification(it) },
                                        onClearAllNotifications = { viewModel.clearAllNotifications() },
                                        onAddSampleAlerts = { viewModel.addSampleCommunicationAlerts() },
                                        onSimulateAlert = { viewModel.simulateIncomingAlert(it) },
                                        onOpenAppDetailsSettings = { XenoNotificationListenerService.openAppDetailsSettings(context) },
                                        onSimulateSms = { viewModel.simulateIncomingSms() },
                                        onReplyNotification = { notif, text -> viewModel.replyToNotification(notif, text) },
                                        onOpenSettings = { viewModel.selectTab(XenoTab.SETTINGS) },
                                        modifier = m
                                    )
    }

    // ---- Navigation state & drawer data (hoisted so the Apps tab can use it) ----
        var showAppDrawer by rememberSaveable { mutableStateOf(false) }
        var showVine by rememberSaveable { mutableStateOf(false) }
        var vineAddApps by rememberSaveable { mutableStateOf(false) }
        var showVineStorage by rememberSaveable { mutableStateOf(false) }
        var showLauncher by rememberSaveable { mutableStateOf(false) }
        val fabVisible = false && // the floating launcher is gone everywhere: the bottom bar and Apps replace it
            
            !showAppDrawer &&
            !showVine &&
            !uiState.isAppAlertsDrawerOpen &&
            uiState.activeChatThread == null &&
            !uiState.showCameraApp &&
            !uiState.showMediaManager &&
            !uiState.showDocsManager &&
            !uiState.showMusicPlayer &&
            !uiState.showFileManager &&
            uiState.activeUtilityApp == null &&
            uiState.selectedVideoItem == null &&
            !uiState.isBrowserFullscreenVideo

        val drawerSections = remember(uiState.spaceClones, unreadSmsCount, uiState.activeSpaceInstanceId, uiState.activeSpaceDock, uiState.minimizedSpaceCloneIds) {
            val glyph: (androidx.compose.ui.graphics.vector.ImageVector, Color, Color, String) -> (@Composable (androidx.compose.ui.unit.Dp) -> Unit) =
                { icon, top, bottom, label -> { size -> GlyphAppIcon(icon, top, bottom, size, label) } }
            listOf(
                DrawerSection(
                    title = "Phone",
                    entries = listOf(
                        DrawerEntry("phone", "Phone", 0, glyph(Icons.Filled.Phone, Color(0xFF34A853), Color(0xFF1E8E3E), "Phone")) {
                            viewModel.selectTab(XenoTab.CALLS)
                        },
                        DrawerEntry("keypad", "Keypad", 0, glyph(Icons.Filled.Dialpad, Color(0xFF4285F4), Color(0xFF1A66D9), "Keypad")) {
                            viewModel.selectTab(XenoTab.KEYPAD)
                        },
                        DrawerEntry("messages", "Messages", unreadSmsCount, glyph(Icons.Filled.Message, Color(0xFF1A73E8), Color(0xFF0B57D0), "Messages")) {
                            viewModel.selectTab(XenoTab.MESSAGES)
                        },
                        DrawerEntry("contacts", "Contacts", 0, glyph(Icons.Filled.Contacts, Color(0xFFFB8C00), Color(0xFFE65100), "Contacts")) {
                            viewModel.selectTab(XenoTab.CONTACTS)
                        },
                        DrawerEntry("settings", "Settings", 0, glyph(Icons.Filled.Settings, Color(0xFF607D8B), Color(0xFF455A64), "Settings")) {
                            viewModel.selectTab(XenoTab.SETTINGS)
                        }
                    )
                ),
                DrawerSection(
                    title = "Vine",
                    entries = listOf(
                        DrawerEntry("add_vine", "Add", 0, { size -> PlusAppIcon(size) }) {
                            vineAddApps = true
                            showVine = true
                        }
                    )
                ),
                DrawerSection(
                    title = "Clone space",
                    entries = uiState.spaceClones.map { clone ->
                        // Open in the background (docked or minimized) = it can be closed from here
                        val running = clone.instanceId in uiState.activeSpaceDock ||
                            clone.instanceId in uiState.minimizedSpaceCloneIds
                        DrawerEntry(
                            key = clone.instanceId,
                            label = resolveCloneCleanLabel(clone),
                            icon = { size -> BrandAppIcon(clone, size) },
                            running = running,
                            menu = buildList {
                                add(DrawerMenuItem("Edit") { viewModel.openEditCloneDialog(clone) })
                                if (running) add(DrawerMenuItem("Close") { viewModel.closeCloneFromDock(clone.instanceId) })
                                add(DrawerMenuItem("Delete", destructive = true) { viewModel.deleteAppClone(clone.instanceId) })
                            },
                            onClick = { viewModel.launchCloneWorkspace(clone.instanceId) }
                        )
                    } + DrawerEntry("add_clone", "Add", 0, { size -> PlusAppIcon(size) }) {
                        viewModel.openAddCloneDialog()
                    }
                ),
                DrawerSection(
                    title = "Tools",
                    entries = listOf(
                        DrawerEntry("browser", "Browser", 0, glyph(Icons.Filled.Public, Color(0xFF1E88E5), Color(0xFF1565C0), "Browser")) {
                            viewModel.selectTab(XenoTab.BROWSER)
                        },
                        DrawerEntry("files", "Files", 0, glyph(Icons.Filled.FolderOpen, Color(0xFFFFB300), Color(0xFFF57C00), "Files")) {
                            viewModel.setShowFileManager(true)
                        },
                        DrawerEntry("gallery", "Gallery", 0, glyph(Icons.Filled.PhotoLibrary, Color(0xFFEC407A), Color(0xFFC2185B), "Gallery")) {
                            viewModel.setShowMediaManager(true)
                        },
                        DrawerEntry("docs", "Docs", 0, glyph(Icons.Filled.Description, Color(0xFF42A5F5), Color(0xFF1976D2), "Docs")) {
                            viewModel.setShowDocsManager(true)
                        },
                        DrawerEntry("music", "Music", 0, glyph(Icons.Filled.Headphones, Color(0xFFAB47BC), Color(0xFF7B1FA2), "Music")) {
                            viewModel.setShowMusicPlayer(true)
                        },
                        DrawerEntry("camera", "Camera", 0, glyph(Icons.Filled.PhotoCamera, Color(0xFF26A69A), Color(0xFF00796B), "Camera")) {
                            viewModel.setShowCameraApp(true)
                        },
                        DrawerEntry("calculator", "Calculator", 0, glyph(Icons.Filled.Calculate, Color(0xFFF59E0B), Color(0xFFEA580C), "Calculator")) {
                            viewModel.setActiveUtilityApp(com.example.ui.viewmodel.UtilityApp.CALCULATOR)
                        },
                        DrawerEntry("alarm", "Alarm", 0, glyph(Icons.Filled.Alarm, Color(0xFF14B8A6), Color(0xFF0F766E), "Alarm")) {
                            viewModel.setActiveUtilityApp(com.example.ui.viewmodel.UtilityApp.ALARM)
                        },
                        DrawerEntry("calendar", "Calendar", 0, glyph(Icons.Filled.CalendarMonth, Color(0xFF3B82F6), Color(0xFF1D4ED8), "Calendar")) {
                            viewModel.setActiveUtilityApp(com.example.ui.viewmodel.UtilityApp.CALENDAR)
                        }
                    )
                )
            )
        }


    // Apps launcher = the drawer's sections minus the "Phone" section (those destinations now live in
    // the bottom bar / dial button), plus a System section so Settings stays one tap away.
    // Vine clones sit in the Apps tab too: tap for the menu, double tap to open
    val vineVm: com.example.vine.VineViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val vineClones by vineVm.clones.collectAsStateWithLifecycle()
    val vineError by vineVm.error.collectAsStateWithLifecycle()
    val vineLocked by vineVm.lockEnabled.collectAsStateWithLifecycle()
    var vineMenuId by rememberSaveable { mutableStateOf<String?>(null) }
    var vinePending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val vineUnlock = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) vinePending?.invoke()
        vinePending = null
    }
    // Vine's lock covers these shortcuts as well
    val behindVineLock: (() -> Unit) -> Unit = { action ->
        val prompt = if (vineVm.lockEnabled.value) {
            context.getSystemService(android.app.KeyguardManager::class.java)
                ?.createConfirmDeviceCredentialIntent(null, null)
        } else null
        if (prompt == null) {
            action()
        } else {
            vinePending = action
            vineUnlock.launch(prompt)
        }
    }
    androidx.compose.runtime.LaunchedEffect(vineError, showVine) {
        // The Vine screen reports its own errors while it is open
        val error = vineError
        if (error != null && !showVine) {
            val message = when (error) {
                com.example.vine.VineError.SPACE -> "Not enough space"
                com.example.vine.VineError.BUSY -> "Too many running"
                else -> "Clone failed"
            }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            vineVm.clearError()
        }
    }

    val appsSections = remember(drawerSections, vineClones, vineLocked) {
        val vineTiles = vineClones.map { clone ->
            DrawerEntry(
                key = clone.id,
                label = clone.label,
                icon = { size -> com.example.vine.ui.VineCloneIcon(vineVm, clone, size) },
                onDoubleClick = { behindVineLock { com.example.vine.ui.openClone(context, vineVm, clone) } },
                onClick = {
                    behindVineLock {
                        vineVm.refreshRunning()
                        vineMenuId = clone.id
                    }
                }
            )
        }
        val storageTile = DrawerEntry(
            key = "vine_storage",
            label = "Storage",
            icon = { size -> GlyphAppIcon(Icons.Filled.Storage, Color(0xFF2E9E4F), Color(0xFF1B6B34), size, "Storage") },
            onClick = { behindVineLock { showVineStorage = true } }
        )
        val launcherTile = DrawerEntry(
            key = "launcher",
            label = "Launcher",
            icon = { size -> GlyphAppIcon(Icons.Filled.Apps, Color(0xFF5C6BC0), Color(0xFF3949AB), size, "Launcher") },
            onClick = { showLauncher = true }
        )
        drawerSections.drop(1).map {
            if (it.title == "Vine") DrawerSection(it.title, vineTiles + storageTile + it.entries) else it
        } + DrawerSection(
            title = "System",
            entries = drawerSections.first().entries.filter { it.key == "settings" } + launcherTile
        )
    }

    val showBottomBar = !isImmersiveVideoActive &&
        (isWideScreen || uiState.activeChatThread == null) &&
        (uiState.currentTab in setOf(XenoTab.CALLS, XenoTab.KEYPAD, XenoTab.CONTACTS, XenoTab.MESSAGES, XenoTab.APPS, XenoTab.SETTINGS) ||
            // the clone manager (no clone open) is a normal screen; an open clone is full screen
            (uiState.currentTab == XenoTab.CLONE_SPACE && uiState.activeSpaceInstanceId == null))

    // Normal full-screen phone app Scaffold (no floating window)
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.systemBars,
            snackbarHost = {},
        ) { innerPadding ->
            val effectivePadding = if (isImmersiveVideoActive) PaddingValues(0.dp) else innerPadding
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(effectivePadding)
                    // The padding above already leaves room for the system bars. Telling child screens so keeps
                    // imePadding() from adding the navigation-bar height a second time (the gap above the keyboard).
                    .consumeWindowInsets(effectivePadding)
                    .nestedScroll(rootNestedScrollConnection)
            ) {
                if (uiState.showCameraApp) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        CameraAppScreen(
                            onClose = { viewModel.setShowCameraApp(false) },
                            onPhotoCaptured = { media ->
                                viewModel.addCustomMedia(media.uri, media.isVideo, media.displayName)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else if (uiState.activeUtilityApp != null) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        when (uiState.activeUtilityApp) {
                            com.example.ui.viewmodel.UtilityApp.CALCULATOR ->
                                com.example.ui.screens.CalculatorScreen(
                                    onClose = { viewModel.setActiveUtilityApp(null) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            com.example.ui.viewmodel.UtilityApp.ALARM ->
                                com.example.ui.screens.AlarmScreen(
                                    onClose = { viewModel.setActiveUtilityApp(null) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            com.example.ui.viewmodel.UtilityApp.CALENDAR ->
                                com.example.ui.screens.CalendarScreen(
                                    onClose = { viewModel.setActiveUtilityApp(null) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            else -> {}
                        }
                    }
                } else if (uiState.selectedVideoItem != null) {
                    VideoPlayerModal(
                        videoItem = uiState.selectedVideoItem!!,
                        isControlsHidden = uiState.isVideoControlsHidden,
                        onToggleHide = { viewModel.setVideoControlsHidden(it) },
                        onClose = { viewModel.selectVideoItem(null) },
                        onDeleteVideo = { viewModel.deleteMediaItem(it) },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (uiState.showFileManager) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        com.example.ui.screens.FileManagerScreen(
                            onClose = { viewModel.setShowFileManager(false) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else if (uiState.showDocsManager) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        DocsManagerScreen(
                            folders = uiState.documentFolders,
                            isLoading = uiState.isLoadingDocs,
                            onRefresh = { viewModel.refreshDocumentFolders() },
                            onOpenDocumentContent = { doc -> viewModel.openDocumentReadOnly(doc) },
                            onClose = { viewModel.setShowDocsManager(false) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else if (uiState.showMusicPlayer) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        MusicPlayerScreen(
                            tracks = uiState.musicTracks,
                            isLoading = uiState.isLoadingMusic,
                            onRefreshScan = { viewModel.refreshMusicTracks() },
                            onToggleFavorite = { trackId -> viewModel.toggleFavoriteMusicTrack(trackId) },
                            onImportAudioUris = { uris -> viewModel.importMusicUris(uris) },
                            onClose = { viewModel.setShowMusicPlayer(false) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else if (uiState.showMediaManager) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        GalleryScreen(
                            gridState = galleryGridState,
                            mediaItems = uiState.mediaItems,
                            filter = uiState.mediaFilter,
                            selectedImageItem = uiState.selectedImageItem,
                            selectedVideoItem = uiState.selectedVideoItem,
                            isControlsHidden = uiState.isVideoControlsHidden,
                            onToggleHide = { viewModel.setVideoControlsHidden(it) },
                            onFilterChange = { viewModel.setMediaFilter(it) },
                            onSelectImage = { viewModel.selectImageItem(it) },
                            onSelectVideo = { viewModel.selectVideoItem(it) },
                            onRefresh = { viewModel.refreshMedia() },
                            onAddCustomMedia = { uri, isVideo, name -> viewModel.addCustomMedia(uri, isVideo, name) },
                            onDeleteMedia = { viewModel.deleteMediaItem(it) },
                            onDeleteDemoMedia = { viewModel.removeDemoMedia() },
                            onClose = { viewModel.setShowMediaManager(false) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        // Main Content View
                        if (isWideScreen && uiState.currentTab == XenoTab.MESSAGES) {
                            // Two panes: conversations on the left, the open chat on the right
                            Row(modifier = Modifier.fillMaxSize()) {
                                renderMessages(Modifier.width(400.dp).fillMaxHeight())
                                androidx.compose.material3.VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                ) {
                                    val openThread = uiState.activeChatThread
                                    if (openThread != null) {
                                        ChatScreen(
                                            thread = openThread,
                                            messages = uiState.activeChatMessages,
                                            onBackClick = { viewModel.closeChat() },
                                            onSendMessage = { text, sim -> viewModel.sendChatMessage(text, sim) },
                                            onDeleteMessage = { viewModel.deleteChatMessage(it) },
                                            onDeleteThread = { viewModel.deleteChatThread(openThread) }
                                        )
                                    } else {
                                        Text(
                                            text = "Select a conversation",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                    }
                                }
                            }
                        } else if (isWideScreen &&
                            uiState.activeChatThread == null &&
                            (uiState.currentTab == XenoTab.CALLS || uiState.currentTab == XenoTab.KEYPAD)
                        ) {
                            // Tablet Home: call history on the left, dialer on the right
                            Row(modifier = Modifier.fillMaxSize()) {
                                renderCalls(Modifier.weight(1f).fillMaxHeight())
                                androidx.compose.material3.VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                renderKeypad(Modifier.width(420.dp).fillMaxHeight())
                            }
                        } else if (uiState.activeChatThread != null) {
                            ChatScreen(
                                thread = uiState.activeChatThread!!,
                                messages = uiState.activeChatMessages,
                                onBackClick = { viewModel.closeChat() },
                                onSendMessage = { text, sim -> viewModel.sendChatMessage(text, sim) },
                                onDeleteMessage = { viewModel.deleteChatMessage(it) },
                                onDeleteThread = {
                                    viewModel.deleteChatThread(uiState.activeChatThread!!)
                                }
                            )
                        } else {
                            val tabMaxWidth = when (uiState.currentTab) {
                                XenoTab.KEYPAD -> 520.dp
                                XenoTab.CALLS, XenoTab.CONTACTS, XenoTab.SETTINGS, XenoTab.APPS -> 720.dp
                                else -> androidx.compose.ui.unit.Dp.Unspecified
                            }
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Box(
                                    modifier = Modifier
                                        .then(
                                            if (tabMaxWidth.isSpecified) Modifier.widthIn(max = tabMaxWidth) else Modifier
                                        )
                                        .fillMaxSize()
                                ) {
                            androidx.compose.animation.Crossfade(
                                targetState = when {
                                    // No clone open: always the Apps launcher. The old Space screen is gone, so leaving
                                    // a clone (Home / Close) goes straight there with nothing flashing in between.
                                    uiState.currentTab == XenoTab.CLONE_SPACE && uiState.activeSpaceInstanceId == null -> XenoTab.APPS
                                    uiState.currentTab == XenoTab.CLONE_SPACE -> XenoTab.BROWSER
                                    else -> uiState.currentTab
                                },
                                animationSpec = androidx.compose.animation.core.tween(150),
                                label = "main_tab"
                            ) { shownTab ->
                            when (shownTab) {
                                XenoTab.CALLS -> {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        renderCalls(Modifier.fillMaxSize())
                                        // Keypad lives behind a dial button (the keypad is not a tab).
                                        // Hidden on tablets, where the keypad is already beside the call list.
                                        if (!isWideScreen) {
                                            FloatingActionButton(
                                                onClick = { viewModel.selectTab(XenoTab.KEYPAD) },
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(Spacing.lg)
                                                    .testTag("dial_fab"),
                                                shape = MaterialTheme.shapes.large,
                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ) {
                                                Icon(Icons.Filled.Dialpad, contentDescription = "Open keypad")
                                            }
                                        }
                                    }
                                }
                                XenoTab.KEYPAD -> {
                                    renderKeypad(Modifier.fillMaxSize())
                                }
                                XenoTab.CONTACTS -> {
                                    ContactsScreen(
                                        listState = contactListState,
                                        contacts = uiState.contacts,
                                        searchQuery = uiState.contactSearchQuery,
                                        onSearchQueryChange = { viewModel.setContactSearchQuery(it) },
                                        onStartSms = { number, name -> viewModel.startChatWithNumber(number, name) },
                                        onStartCall = { number, name -> viewModel.startCall(number = number, name = name) },
                                        onWhatsAppCall = { number, name -> viewModel.initiateWhatsAppCall(context, number, name) },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                XenoTab.MESSAGES -> {
                                    renderMessages(Modifier.fillMaxSize())
                                }
                                XenoTab.BROWSER, XenoTab.CLONE_SPACE -> {
                                    BrowserHubScreen(
                                        dualTab = uiState.browserDualTab,
                                        onDualTabChanged = { viewModel.setBrowserDualTab(it) },
                                        tabs = uiState.browserTabs,
                                        activeTabId = uiState.activeBrowserTabId,
                                        history = uiState.browserHistory,
                                        showTabSwitcher = uiState.showTabSwitcher,
                                        showHistoryDialog = uiState.showHistoryDialog,
                                        onOpenNewTab = { viewModel.openNewBrowserTab(it) },
                                        onSelectTab = { viewModel.selectBrowserTab(it) },
                                        onCloseTab = { 
                                            com.example.ui.screens.BrowserWebViewPool.remove(it)
                                            viewModel.closeBrowserTab(it) 
                                        },
                                        onUpdateTabUrl = { url, title -> viewModel.updateActiveTabUrl(url, title) },
                                        onUpdateTabLoading = { isLoading, progress -> viewModel.updateActiveTabLoading(isLoading, progress) },
                                        onUpdateTabNavState = { back, fwd -> viewModel.updateActiveTabNavState(back, fwd) },
                                        onToggleTabDesktopMode = { viewModel.toggleActiveTabDesktopMode() },
                                        onSetShowTabSwitcher = { viewModel.setShowTabSwitcher(it) },
                                        onSetShowHistoryDialog = { viewModel.setShowHistoryDialog(it) },
                                        onClearHistory = { viewModel.clearBrowserHistory() },
                                        isBrowserFullscreenVideo = uiState.isBrowserFullscreenVideo,
                                        onSetBrowserFullscreenVideo = { viewModel.setBrowserFullscreenVideo(it) },
                                        spaceClones = uiState.spaceClones,
                                        activeSpaceDock = uiState.activeSpaceDock,
                                        minimizedCloneIds = uiState.minimizedSpaceCloneIds,
                                        activeSpaceInstance = uiState.activeSpaceInstance,
                                        showAddCloneDialog = uiState.showAddCloneDialog,
                                        selectedCloneForEdit = uiState.selectedCloneForEdit,
                                        onLaunchClone = { viewModel.launchCloneWorkspace(it) },
                                        onCloseCloneWorkspace = { viewModel.closeCloneWorkspace() },
                                        onMinimizeCloneWorkspace = { viewModel.minimizeCloneWorkspace() },
                                        onExitToHome = { viewModel.selectTab(XenoTab.APPS) },
                                        onOpenAddClone = { viewModel.openAddCloneDialog() },
                                        onCloseAddClone = { viewModel.closeAddCloneDialog() },
                                        onCreateClone = { pkg, appName, name, badgeTag, badgeColorHex ->
                                            viewModel.createAppClone(pkg, appName, name, badgeTag, badgeColorHex)
                                        },
                                        onOpenEditClone = { viewModel.openEditCloneDialog(it) },
                                        onCloseEditClone = { viewModel.closeEditCloneDialog() },
                                        onUpdateClone = { viewModel.updateAppClone(it) },
                                        onDeleteClone = { viewModel.deleteAppClone(it) },
                                        onCloseFromDock = { viewModel.closeCloneFromDock(it) },
                                        onCloneUrlChanged = { instanceId, url -> viewModel.updateCloneCurrentUrl(instanceId, url) },
                                        onToggleDesktopMode = { viewModel.toggleCloneDesktopMode(it) },
                                        onSetShowMediaManager = { viewModel.setShowMediaManager(it) },
                                        onSetShowDocsManager = { viewModel.setShowDocsManager(it) },
                                        onSetShowMusicPlayer = { viewModel.setShowMusicPlayer(it) },
                                        onOpenCamera = { viewModel.setShowCameraApp(true) },
                                        onOpenCalculator = { viewModel.setActiveUtilityApp(com.example.ui.viewmodel.UtilityApp.CALCULATOR) },
                                        onOpenAlarm = { viewModel.setActiveUtilityApp(com.example.ui.viewmodel.UtilityApp.ALARM) },
                                        onOpenCalendar = { viewModel.setActiveUtilityApp(com.example.ui.viewmodel.UtilityApp.CALENDAR) },
                                        onBackToHome = { viewModel.selectTab(XenoTab.APPS) }
                                    )
                                }
                                XenoTab.APPS -> {
                                    AppsScreen(
                                        sections = appsSections,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    // The add / edit app dialogs live here now (they used to be inside the Space screen)
                                    if (uiState.showAddCloneDialog) {
                                        AddCloneDialog(
                                            onDismiss = { viewModel.closeAddCloneDialog() },
                                            onCloneCreated = { pkg, appName, name, badgeTag, badgeColorHex ->
                                                viewModel.createAppClone(pkg, appName, name, badgeTag, badgeColorHex)
                                            }
                                        )
                                    }
                                    uiState.selectedCloneForEdit?.let { cloneToEdit ->
                                        EditCloneDialog(
                                            instance = cloneToEdit,
                                            onDismiss = { viewModel.closeEditCloneDialog() },
                                            onSave = { viewModel.updateAppClone(it) },
                                            onDelete = { viewModel.deleteAppClone(it) }
                                        )
                                    }
                                }
                                XenoTab.SETTINGS -> {
                                    SettingsScreen(
                                        isDefaultDialer = uiState.isDefaultDialer,
                                        isDefaultSms = uiState.isDefaultSms,
                                        onRequestDefaultDialer = {
                                            TelecomHelper.createRequestDefaultDialerIntent(context)?.let { context.startActivity(it) }
                                        },
                                        onRequestDefaultSms = {
                                            TelecomHelper.createRequestDefaultSmsIntent(context)?.let { context.startActivity(it) }
                                        },
                                        onPermissionsUpdated = { viewModel.loadAllData(forceRefresh = true) },
                                        onSimulateSms = { viewModel.simulateIncomingSms() },
                                        preventOverlayApps = uiState.preventOverlayApps,
                                        onTogglePreventOverlayApps = { viewModel.setPreventOverlayApps(it) },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> {
                                    CallsScreen(
                                        callLogs = uiState.callLogs,
            favorites = remember(uiState.contacts) { uiState.contacts.filter { it.isFavorite } },
                                        filter = uiState.callFilter,
                                        onFilterChange = { viewModel.setCallFilter(it) },
                                        onDeleteCall = { viewModel.deleteCallLog(it) },
                                        onClearAll = { viewModel.clearAllCallLogs() },
                                        onClearMissedCalls = { viewModel.clearMissedCallLogs() },
                                        onMarkMissedSeen = { viewModel.markMissedCallsAsSeen() },
                                        onStartSms = { number, name -> viewModel.startChatWithNumber(number, name) },
                                        onOpenContacts = { viewModel.selectTab(XenoTab.CONTACTS) },
                                        onStartCall = { number, name -> viewModel.startCall(number = number, name = name) },
                                        onStartCallWithSim = { number, name, sim -> viewModel.startCall(number = number, name = name, simCard = sim) },
                                        onWhatsAppCall = { number, name -> viewModel.initiateWhatsAppCall(context, number, name) },
                                        onOpenSettings = { viewModel.selectTab(XenoTab.SETTINGS) },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            }
                                }
                            }
                        }
                        }
                        if (showBottomBar) {
                            XenoBottomBar(
                                currentTab = uiState.currentTab,
                                missedCalls = uiState.unseenMissedCallsCount,
                                unreadSms = unreadSmsCount,
                                onSelect = { viewModel.selectTab(it) }
                            )
                        }
                    }
                }
            }
        }

        val drawerContext = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.LaunchedEffect(uiState.spaceClones) {
            preloadBrandIcons(drawerContext, uiState.spaceClones)
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = fabVisible,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
            modifier = Modifier.zIndex(20f)
        ) {
            AppDrawerFab(
                onClick = {
                    viewModel.setAppAlertsDrawerOpen(false)
                    showAppDrawer = true
                },
                modifier = Modifier.zIndex(20f)
            )
        }
        // Vine: in-app app cloner (full-screen, closes back to wherever the user was)
        if (showVine) {
            VineScreen(
                onClose = {
                    showVine = false
                    vineAddApps = false
                },
                startInPicker = vineAddApps,
                modifier = Modifier.fillMaxSize().zIndex(26f)
            )
        }

        if (showVineStorage) {
            com.example.vine.ui.VineStorageScreen(
                vm = vineVm,
                onClose = { showVineStorage = false },
                modifier = Modifier.fillMaxSize().zIndex(26f)
            )
        }

        if (showLauncher) {
            com.example.ui.components.LauncherSheet(onDismiss = { showLauncher = false })
        }

        // The menu of a Vine clone tapped in the Apps tab
        val vineMenu = vineClones.firstOrNull { it.id == vineMenuId }
        if (vineMenu != null && !showVine) {
            com.example.vine.ui.CloneActions(vineVm, vineMenu) { vineMenuId = null }
        }

        AppDrawerModal(
            visible = showAppDrawer,
            sections = drawerSections,
            onDismiss = { showAppDrawer = false },
            modifier = Modifier.zIndex(24f)
        )

        // Built-in file / photo picker for every upload button in the app's web views
        InAppPickerOverlay(modifier = Modifier.zIndex(60f))

        // App Alerts Drawer Overlay (full screen overlay)
        AppAlertsDrawerOverlay(
            isOpen = uiState.isAppAlertsDrawerOpen,
            onCloseDrawer = { viewModel.setAppAlertsDrawerOpen(false) },
            notifications = uiState.deviceNotifications,
            hasNotificationAccess = uiState.hasNotificationAccess,
            onRequestNotificationAccess = {
                XenoNotificationListenerService.openNotificationSettings(context)
            },
            onDismissNotification = { viewModel.dismissNotification(it) },
            onClearAllNotifications = { viewModel.clearAllNotifications() },
            onAddSampleAlerts = { viewModel.addSampleCommunicationAlerts() },
            onSimulateAlert = { viewModel.simulateIncomingAlert(it) },
            onOpenAppDetailsSettings = { XenoNotificationListenerService.openAppDetailsSettings(context) },
            onSimulateSms = { viewModel.simulateIncomingSms() },
            incomingWhatsAppCall = uiState.incomingWhatsAppCall,
            onAcceptWhatsAppCall = { viewModel.acceptWhatsAppCall(it) },
            onDeclineWhatsAppCall = { viewModel.declineWhatsAppCall() },
            onSpeedBoost = { viewModel.triggerSpeedBoost() },
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier
                .fillMaxSize()
                // Above Vine (26) while it is open, or the drawer would open hidden behind it
                .zIndex(if (showVine) 30f else 25f)
        )



        // Top In-App Notification Popup Overlay (Call banner & SMS banner)
        InAppNotificationOverlay(
            incomingSms = uiState.incomingSmsPopup,
            incomingCall = uiState.incomingCallPopup,
            onMarkSmsRead = { viewModel.markSmsPopupAsRead(it) },
            onReplySms = { viewModel.replySmsPopup(it) },
            onDismissSms = { viewModel.dismissSmsPopup() },
            onAcceptCall = { viewModel.acceptCallPopup(it) },
            onDeclineCall = { viewModel.declineCallPopup(it) },
            onDismissCall = { viewModel.dismissIncomingCallPopup() },
            onExpandCall = { viewModel.openFullScreenIncomingCall(it.callerNumber, it.callerName) },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(30f)
        )

        // New Chat Dialog
        if (uiState.showNewChatDialog) {
            NewChatDialog(
                contacts = uiState.contacts,
                onDismiss = { viewModel.setShowNewChatDialog(false) },
                onStartChat = { number, name ->
                    viewModel.startChatWithNumber(number, name)
                }
            )
        }

        // In-App Floating PiP WhatsApp Call Overlay
        WhatsAppCallFloatingOverlay(
            session = uiState.activeInAppWhatsAppCall,
            durationSecondsFlow = viewModel.whatsAppCallDuration,
            onEndCall = { viewModel.endInAppWhatsAppCall() },
            modifier = Modifier.zIndex(35f)
        )

        // Super Speed Boost Overlay
        if (uiState.showSpeedBoostOverlay) {
            com.example.ui.components.SpeedBoostOverlay(
                isBoosting = uiState.isBoosting,
                result = uiState.speedBoostResult,
                onDismiss = { viewModel.dismissSpeedBoostOverlay() }
            )
        }
    }
}

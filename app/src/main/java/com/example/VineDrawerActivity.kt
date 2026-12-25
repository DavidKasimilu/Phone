package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.example.telecom.XenoNotificationListenerService
import com.example.ui.screens.AppAlertsDrawerOverlay
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The notification drawer on a see-through screen, opened by pulling down over a cloned app.
 * Clones run in their own processes, so the drawer cannot be drawn inside their windows.
 */
class VineDrawerActivity : ComponentActivity() {
    private val access = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        noAnimation()
        setContent {
            MyApplicationTheme {
                val notifications by XenoNotificationListenerService.notificationsFlow.collectAsState()
                var open by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                LaunchedEffect(Unit) { open = true }
                AppAlertsDrawerOverlay(
                    isOpen = open,
                    onCloseDrawer = {
                        open = false
                        // Time for the drawer to slide away before the screen goes
                        scope.launch {
                            delay(280)
                            finish()
                        }
                    },
                    notifications = notifications,
                    hasNotificationAccess = access.value,
                    onRequestNotificationAccess = {
                        XenoNotificationListenerService.openNotificationSettings(this)
                    },
                    onDismissNotification = { XenoNotificationListenerService.dismissNotification(it) },
                    onClearAllNotifications = { XenoNotificationListenerService.clearAll() },
                    onOpenAppDetailsSettings = { XenoNotificationListenerService.openAppDetailsSettings(this) },
                    shape = RoundedCornerShape(0.dp)
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        access.value = XenoNotificationListenerService.isNotificationAccessGranted(this)
        if (access.value) XenoNotificationListenerService.tryRebind(this)
    }

    // Leaving it (a notification opened something, or Home) must not leave a see-through screen behind
    override fun onStop() {
        super.onStop()
        finish()
    }

    override fun finish() {
        super.finish()
        noAnimation()
    }

    @Suppress("DEPRECATION")
    private fun noAnimation() = overridePendingTransition(0, 0)
}

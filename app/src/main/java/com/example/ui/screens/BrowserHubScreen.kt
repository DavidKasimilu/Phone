package com.example.ui.screens

import com.example.data.models.MediaItem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.models.BrowserHistoryItem
import com.example.data.models.ClonedAppInstance
import com.example.data.models.WebTab
import com.example.ui.components.AddCloneDialog
import com.example.ui.components.EditCloneDialog
import com.example.ui.viewmodel.BrowserDualTab

@Composable
fun BrowserHubScreen(
    dualTab: BrowserDualTab,
    onDualTabChanged: (BrowserDualTab) -> Unit,

    // Browser parameters
    tabs: List<WebTab>,
    activeTabId: String,
    history: List<BrowserHistoryItem>,
    showTabSwitcher: Boolean,
    showHistoryDialog: Boolean,
    onOpenNewTab: (String) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onUpdateTabUrl: (String, String) -> Unit,
    onUpdateTabLoading: (Boolean, Int) -> Unit,
    onUpdateTabNavState: (Boolean, Boolean) -> Unit,
    onToggleTabDesktopMode: () -> Unit = {},
    onSetShowTabSwitcher: (Boolean) -> Unit,
    onSetShowHistoryDialog: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    isBrowserFullscreenVideo: Boolean = false,
    onSetBrowserFullscreenVideo: (Boolean) -> Unit = {},

    // Space Sandbox parameters
    spaceClones: List<ClonedAppInstance>,
    activeSpaceDock: List<String>,
    minimizedCloneIds: List<String> = emptyList(),
    activeSpaceInstance: ClonedAppInstance?,
    showAddCloneDialog: Boolean,
    selectedCloneForEdit: ClonedAppInstance?,
    onLaunchClone: (String) -> Unit,
    onCloseCloneWorkspace: () -> Unit,
    onMinimizeCloneWorkspace: () -> Unit = {},
    /** Called after an app is closed or minimized: go back to the home screen, not the clone space. */
    onExitToHome: () -> Unit = {},
    onOpenAddClone: () -> Unit,
    onCloseAddClone: () -> Unit,
    onCreateClone: (packageName: String, appName: String, displayName: String, badgeTag: String, badgeColorHex: String) -> Unit,
    onOpenEditClone: (ClonedAppInstance) -> Unit,
    onCloseEditClone: () -> Unit,
    onUpdateClone: (ClonedAppInstance) -> Unit,
    onDeleteClone: (String) -> Unit,
    onCloseFromDock: (String) -> Unit,
    onCloneUrlChanged: (instanceId: String, url: String) -> Unit,
    onToggleDesktopMode: (instanceId: String) -> Unit,

    // Built-in apps
    onSetShowMediaManager: (Boolean) -> Unit = {},
    onSetShowDocsManager: (Boolean) -> Unit = {},
    onSetShowMusicPlayer: (Boolean) -> Unit = {},
    onOpenCamera: () -> Unit = {},
    onOpenCalculator: () -> Unit = {},
    onOpenAlarm: () -> Unit = {},
    onOpenCalendar: () -> Unit = {},
    onBackToHome: () -> Unit = {},

    modifier: Modifier = Modifier
) {
    // Files opened from the browser menu / downloads list (the drawer's Files app is hosted by MainActivity)
    var showFiles by remember { mutableStateOf(false) }
    var filesStartPath by remember { mutableStateOf<String?>(null) }
    if (showFiles) {
        FileManagerScreen(
            onClose = { showFiles = false },
            startPath = filesStartPath,
            modifier = modifier
        )
        return
    }

    // An open clone fills the screen. WhatsApp and Instagram have their own lean screens.
    if (activeSpaceInstance != null && activeSpaceInstance.targetUrl.isNotBlank() && dualTab == BrowserDualTab.SPACE) {
        val openInBrowser: (String) -> Unit = { url ->
            onOpenNewTab(url)
            onCloseCloneWorkspace()
            onDualTabChanged(BrowserDualTab.BROWSER)
        }
        val urlChanged: (String) -> Unit = { url -> onCloneUrlChanged(activeSpaceInstance.instanceId, url) }
        when (socialKindOf(activeSpaceInstance)) {
            SocialKind.WHATSAPP -> WhatsAppScreen(
                instance = activeSpaceInstance,
                onMinimize = { onMinimizeCloneWorkspace(); onExitToHome() },
                onClose = { onCloseCloneWorkspace(); onExitToHome() },
                onUrlChanged = urlChanged,
                onOpenInBrowser = openInBrowser,
                modifier = modifier
            )
            SocialKind.INSTAGRAM -> InstagramScreen(
                instance = activeSpaceInstance,
                onMinimize = { onMinimizeCloneWorkspace(); onExitToHome() },
                onClose = { onCloseCloneWorkspace(); onExitToHome() },
                onUrlChanged = urlChanged,
                onOpenInBrowser = openInBrowser,
                modifier = modifier
            )
            null -> CloneWorkspaceScreen(
                instance = activeSpaceInstance,
                onCloseWorkspace = { onCloseCloneWorkspace(); onExitToHome() },
                onMinimizeWorkspace = { onMinimizeCloneWorkspace(); onExitToHome() },
                onUrlChanged = urlChanged,
                onToggleDesktopMode = { onToggleDesktopMode(activeSpaceInstance.instanceId) },
                onOpenInBrowser = openInBrowser,
                modifier = modifier
            )
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("browser_hub_screen")
    ) {
        // Main Content View
        Box(modifier = Modifier.fillMaxSize()) {
            when (dualTab) {
                BrowserDualTab.BROWSER -> {
                    BrowserScreen(
                        tabs = tabs,
                        activeTabId = activeTabId,
                        history = history,
                        showTabSwitcher = showTabSwitcher,
                        showHistoryDialog = showHistoryDialog,
                        onOpenNewTab = onOpenNewTab,
                        onSelectTab = onSelectTab,
                        onCloseTab = onCloseTab,
                        onUpdateTabUrl = onUpdateTabUrl,
                        onUpdateTabLoading = onUpdateTabLoading,
                        onUpdateTabNavState = onUpdateTabNavState,
                        onToggleTabDesktopMode = onToggleTabDesktopMode,
                        onSetShowTabSwitcher = onSetShowTabSwitcher,
                        onSetShowHistoryDialog = onSetShowHistoryDialog,
                        onClearHistory = onClearHistory,
                        onOpenDownloads = { onDualTabChanged(BrowserDualTab.DOWNLOADS) },
                        onOpenFiles = {
                            filesStartPath = null
                            showFiles = true
                        },
                        onOpenDownloadedFile = { folder ->
                            filesStartPath = folder
                            showFiles = true
                        },
                        isBrowserFullscreenVideo = isBrowserFullscreenVideo,
                        onSetBrowserFullscreenVideo = onSetBrowserFullscreenVideo
                    )
                }
                BrowserDualTab.SPACE -> {
                    SpaceSandboxScreen(
                        clones = spaceClones,
                        activeDockIds = activeSpaceDock,
                        minimizedCloneIds = minimizedCloneIds,
                        onLaunchInstance = onLaunchClone,
                        onOpenAddClone = onOpenAddClone,
                        onOpenEditClone = onOpenEditClone,
                        onDeleteClone = onDeleteClone,
                        onCloseFromDock = onCloseFromDock,
                        onOpenMedia = { onSetShowMediaManager(true) },
                        onOpenDocs = { onSetShowDocsManager(true) },
                        onOpenMusic = { onSetShowMusicPlayer(true) },
                        onOpenCamera = onOpenCamera,
                        onOpenCalculator = onOpenCalculator,
                        onOpenAlarm = onOpenAlarm,
                        onOpenCalendar = onOpenCalendar,
                        onBackToBrowser = { onDualTabChanged(BrowserDualTab.BROWSER) },
                        onBackToHome = onBackToHome
                    )
                }
                BrowserDualTab.DOWNLOADS -> {
                    DownloadsScreen(
                        onClose = { onDualTabChanged(BrowserDualTab.BROWSER) },
                        onShowInFiles = { path ->
                            filesStartPath = path
                            showFiles = true
                        }
                    )
                }
            }
        }
    }

    // Modal: Add / Clone App
    if (showAddCloneDialog) {
        AddCloneDialog(
            onDismiss = onCloseAddClone,
            onCloneCreated = onCreateClone
        )
    }

    // Modal: Edit / Rename Clone
    selectedCloneForEdit?.let { cloneToEdit ->
        EditCloneDialog(
            instance = cloneToEdit,
            onDismiss = onCloseEditClone,
            onSave = onUpdateClone,
            onDelete = onDeleteClone
        )
    }
}

package com.example.vine.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import android.widget.Toast
import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import com.example.vine.CloneSettings
import androidx.compose.foundation.Image
import androidx.compose.material3.Switch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.CleaningServices
import kotlinx.coroutines.delay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.vine.InstalledApp
import com.example.vine.VineClone
import com.example.vine.VineError
import com.example.vine.VineEngine
import com.example.vine.VineViewModel
import com.example.vine.runtime.ProbeId

private val VineGreen = Color(0xFF2E9E4F)

/** Vine home: the cloned apps grid. Plus opens the picker with the apps installed on the phone. */
@Composable
fun VineScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    startInPicker: Boolean = false,
    vm: VineViewModel = viewModel(),
) {
    val lockOn by vm.lockEnabled.collectAsState()
    var unlocked by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) unlocked = true
    }
    val authenticate: () -> Unit = {
        val km = ctx.getSystemService(KeyguardManager::class.java)
        val intent = km?.createConfirmDeviceCredentialIntent(null, null)
        if (intent == null) {
            unlocked = true
        } else {
            launcher.launch(intent)
        }
    }
    if (lockOn && !unlocked) {
        BackHandler { onClose() }
        LaunchedEffect(Unit) { authenticate() }
        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().clickable { authenticate() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Lock, null, tint = VineGreen, modifier = Modifier.size(72.dp))
            }
        }
    } else {
        VineHome(onClose, modifier, startInPicker, vm)
    }
}

@Composable
private fun VineHome(onClose: () -> Unit, modifier: Modifier, startInPicker: Boolean, vm: VineViewModel) {
    val clones by vm.clones.collectAsState()
    val error by vm.error.collectAsState()
    val running by vm.running.collectAsState()
    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshRunning()
            delay(2000)
        }
    }
    val ctx = LocalContext.current

    var picker by rememberSaveable { mutableStateOf(startInPicker) }
    LaunchedEffect(Unit) { if (picker) vm.loadApps() }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    val lockOn by vm.lockEnabled.collectAsState()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler {
        if (picker) picker = false else onClose()
    }

    LaunchedEffect(error) {
        error?.let {
            Toast.makeText(
                ctx,
                when (it) {
                    VineError.SPACE -> "Not enough space"
                    VineError.BUSY -> "Too many running"
                    else -> "Clone failed"
                },
                Toast.LENGTH_SHORT,
            ).show()
            vm.clearError()
        }
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            TopRow(
                leading = if (picker) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowBack,
                onLeading = { if (picker) picker = false else onClose() },
                trailing = if (picker) null else Icons.Filled.Add,
                onTrailing = {
                    vm.loadApps()
                    picker = true
                },
                extra = {
                    if (picker) {
                        IconButton(onClick = {
                            searching = !searching
                            if (!searching) query = ""
                        }) { Icon(Icons.Filled.Search, null, tint = if (searching) VineGreen else LocalContentColor.current) }
                    } else {
                        IconButton(onClick = { vm.setLock(!lockOn) }) {
                            Icon(
                                if (lockOn) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                null,
                                tint = if (lockOn) VineGreen else LocalContentColor.current,
                            )
                        }
                    }
                },
            )
            if (picker && searching) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (picker) {
                PickerGrid(vm, query) { picker = false }
            } else if (clones.isEmpty()) {
                EmptyState(onAdd = {
                    vm.loadApps()
                    picker = true
                })
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(88.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(clones, key = { it.id }) { clone ->
                        CloneTile(
                            vm, clone, clone.id in running,
                            onClick = { selectedId = clone.id },
                            onDoubleClick = { openClone(ctx, vm, clone) },
                        )
                    }
                }
            }
        }
    }

    val selected = clones.firstOrNull { it.id == selectedId }
    if (selected != null) {
        CloneActions(vm, selected) { selectedId = null }
    }
}

@Composable
private fun TopRow(
    leading: androidx.compose.ui.graphics.vector.ImageVector,
    onLeading: () -> Unit,
    trailing: androidx.compose.ui.graphics.vector.ImageVector?,
    onTrailing: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onLeading) { Icon(leading, null) }
        Spacer(Modifier.weight(1f))
        extra?.invoke()
        if (trailing != null) {
            IconButton(
                onClick = onTrailing,
                colors = IconButtonDefaults.iconButtonColors(containerColor = VineGreen, contentColor = Color.White),
            ) { Icon(trailing, null) }
        } else {
            Spacer(Modifier.width(48.dp))
        }
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Icon(Icons.Filled.Eco, null, tint = VineGreen.copy(alpha = 0.35f), modifier = Modifier.size(96.dp))
            IconButton(
                onClick = onAdd,
                modifier = Modifier.size(64.dp),
                colors = IconButtonDefaults.iconButtonColors(containerColor = VineGreen, contentColor = Color.White),
            ) { Icon(Icons.Filled.Add, null, modifier = Modifier.size(32.dp)) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CloneTile(
    vm: VineViewModel,
    clone: VineClone,
    isRunning: Boolean,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit,
) {
    val icon = remember(clone.id) {
        BitmapFactory.decodeFile(vm.store.iconFile(clone.id).absolutePath)?.asImageBitmap()
    }
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).combinedClickable(onClick = onClick, onDoubleClick = onDoubleClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            if (icon != null) {
                Image(icon, null, Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)))
            } else {
                Box(Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)).background(Color.Gray.copy(alpha = 0.3f)))
            }
            if (isRunning) {
                Box(Modifier.align(Alignment.TopEnd).size(11.dp).clip(CircleShape).background(Color(0xFF00E676)))
            }
        }
        Spacer(Modifier.size(6.dp))
        Text(clone.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PickerGrid(vm: VineViewModel, query: String, onDone: () -> Unit) {
    val apps by vm.apps.collectAsState()
    val busy by vm.busy.collectAsState()

    if (apps.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = VineGreen)
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(80.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }, key = { it.pkg }) { app ->
            PickerTile(app, progress = busy?.takeIf { it.first == app.pkg }?.second, enabled = busy == null) {
                vm.clone(app, onDone)
            }
        }
    }
}

@Composable
private fun PickerTile(app: InstalledApp, progress: Float?, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .alpha(if (enabled || progress != null) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Image(app.icon.asImageBitmap(), null, Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)))
            if (progress != null) {
                CircularProgressIndicator(
                    progress = { progress },
                    color = VineGreen,
                    modifier = Modifier.size(54.dp),
                    strokeWidth = 3.dp,
                )
            }
        }
        Spacer(Modifier.size(6.dp))
        Text(app.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val DangerRed = Color(0xFFD32F2F)
private val WarnAmber = Color(0xFFF9A825)

/** The clone's own icon, at whatever size the launcher asks for. */
@Composable
internal fun VineCloneIcon(vm: VineViewModel, clone: VineClone, size: androidx.compose.ui.unit.Dp) {
    val icon = remember(clone.id) {
        BitmapFactory.decodeFile(vm.store.iconFile(clone.id).absolutePath)?.asImageBitmap()
    }
    val shape = Modifier.size(size).clip(RoundedCornerShape(14.dp))
    if (icon != null) Image(icon, null, shape) else Box(shape.background(Color.Gray.copy(alpha = 0.3f)))
}

/** Starts a clone without going through its menu. */
internal fun openClone(ctx: android.content.Context, vm: VineViewModel, clone: VineClone) {
    if (!VineEngine.runtimeSupported) return
    vm.open(clone) { intent -> if (intent != null) ctx.startActivity(intent) }
}

internal fun copyText(ctx: android.content.Context, text: String) {
    ctx.getSystemService(android.content.ClipboardManager::class.java)
        ?.setPrimaryClip(android.content.ClipData.newPlainText("vine", text))
    Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
}

/** One line of the clone menu: icon, name, and whatever belongs at its end. */
@Composable
private fun MenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    name: String,
    tint: Color = LocalContentColor.current,
    enabled: Boolean = true,
    onClick: () -> Unit,
    end: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick).alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(name, color = tint, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        end()
    }
}

@Composable
private fun CopyButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Filled.ContentCopy, "Copy report", tint = VineGreen, modifier = Modifier.size(20.dp))
    }
}

private const val DISPLAY_PAGE = "Display and window"
private const val FIX_PAGE = "Fix problems"
private const val DATA_PAGE = "App data and updates"

@Composable
private fun RowScope.ActionButton(
    name: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.weight(1f).height(52.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = tint,
        ),
        contentPadding = PaddingValues(horizontal = 4.dp),
    ) { Text(name, maxLines = 1) }
}

/** A line of the menu that opens a group of settings. */
@Composable
private fun PageRow(name: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.Gray)
    }
}

/** The menu of a clone: a bottom sheet with the main actions, and settings grouped behind three rows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CloneActions(vm: VineViewModel, clone: VineClone, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var renaming by rememberSaveable(clone.id) { mutableStateOf(false) }
    var deleteArmed by rememberSaveable(clone.id) { mutableStateOf(false) }
    var clearArmed by rememberSaveable(clone.id) { mutableStateOf(false) }
    var name by rememberSaveable(clone.id) { mutableStateOf(clone.label) }
    var s by remember(clone.id) { mutableStateOf(vm.settings(clone.id)) }
    val running by vm.running.collectAsState()
    val busy by vm.busy.collectAsState()
    val probe by vm.probe.collectAsState()
    val isRunning = clone.id in running
    val refreshing = busy?.first == clone.pkg
    val test = probe?.takeIf { it.cloneId == clone.id }
    val hasLogs = remember(clone.id, isRunning, test?.running, clearArmed) {
        listOf("boot.txt", "report.txt", "crash.txt", "swallowed.txt", "screens.txt", "start.txt", "anr.txt")
            .any { java.io.File(vm.store.cloneDir(clone.id), it).exists() }
    }
    val icon = remember(clone.id) {
        BitmapFactory.decodeFile(vm.store.iconFile(clone.id).absolutePath)?.asImageBitmap()
    }

    fun update(n: CloneSettings) {
        s = n
        vm.saveSettings(clone.id, n)
    }
    var logText by remember(clone.id) { mutableStateOf<String?>(null) }
    val showLogs = {
        vm.collectLogs(clone.id) { logText = it }
    }

    var page by rememberSaveable(clone.id) { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) Image(icon, null, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(clone.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (isRunning) "Running" else "Not running",
                        color = if (isRunning) VineGreen else Color.Gray,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            if (renaming) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(40) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            vm.rename(clone.id, name)
                            onDismiss()
                        }),
                    )
                    MenuRow(Icons.Filled.Check, "Save name", VineGreen, onClick = {
                        vm.rename(clone.id, name)
                        onDismiss()
                    })
                    MenuRow(Icons.Filled.Close, "Cancel", onClick = { renaming = false })
                return@Column
            }

            if (page.isNotEmpty()) {
                MenuRow(Icons.AutoMirrored.Filled.ArrowBack, page, onClick = { page = "" })
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
            }

            when (page) {
                "" -> {
                    Button(
                        onClick = {
                            vm.open(clone) { intent ->
                                if (intent != null) ctx.startActivity(intent)
                                onDismiss()
                            }
                        },
                        enabled = VineEngine.runtimeSupported,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VineGreen, contentColor = Color.White),
                    ) { Text("Open") }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionButton("Stop", enabled = isRunning) { vm.stop(clone) }
                        ActionButton("Rename") { renaming = true }
                        ActionButton(if (deleteArmed) "Confirm?" else "Delete", DangerRed) {
                            if (deleteArmed) {
                                vm.delete(clone.id)
                                onDismiss()
                            } else {
                                deleteArmed = true
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    PageRow(DISPLAY_PAGE) { page = DISPLAY_PAGE }
                    PageRow(FIX_PAGE) { page = FIX_PAGE }
                    PageRow(DATA_PAGE) { page = DATA_PAGE }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    MenuRow(Icons.Filled.Download, "Download logs", onClick = {
                        vm.downloadLogs { path ->
                            Toast.makeText(
                                ctx,
                                if (path != null) "Saved to $path" else "Couldn't save the logs",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    })
                }
                DISPLAY_PAGE -> {
                val direction = when (s.orientation) {
                    1 -> Icons.Filled.StayCurrentPortrait to "Portrait"
                    2 -> Icons.Filled.StayCurrentLandscape to "Landscape"
                    else -> Icons.Filled.ScreenRotation to "Auto"
                }
                MenuRow(direction.first, "Screen direction", onClick = { update(s.copy(orientation = (s.orientation + 1) % 3)) }) {
                    Text(direction.second, color = VineGreen, modifier = Modifier.padding(end = 4.dp))
                }
                MenuRow(Icons.Filled.Fullscreen, "Full screen", onClick = { update(s.copy(fullscreen = !s.fullscreen)) }) {
                    Switch(checked = s.fullscreen, onCheckedChange = { update(s.copy(fullscreen = it)) })
                }
                MenuRow(Icons.Filled.Visibility, "Keep screen on", onClick = { update(s.copy(keepAwake = !s.keepAwake)) }) {
                    Switch(checked = s.keepAwake, onCheckedChange = { update(s.copy(keepAwake = it)) })
                }
                MenuRow(Icons.Filled.Layers, "Separate window", onClick = { update(s.copy(ownTask = !s.ownTask)) }) {
                    Switch(checked = s.ownTask, onCheckedChange = { update(s.copy(ownTask = it)) })
                }
                // Applies on the next start, so a running clone is stopped
                val bolt = {
                    vm.stop(clone)
                    update(s.copy(engine2 = !s.engine2))
                }
                MenuRow(Icons.Filled.Bolt, "Extra compatibility", if (s.engine2) WarnAmber else LocalContentColor.current, onClick = bolt) {
                    Switch(checked = s.engine2, onCheckedChange = { bolt() })
                }
                }
                FIX_PAGE -> {
                MenuRow(Icons.Filled.Science, "Test loading", onClick = { vm.probe(clone, deep = false) }) {
                    if (test?.running == true) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = VineGreen, strokeWidth = 2.dp)
                    } else if (test != null) {
                        CopyButton { copyText(ctx, test.report.text(clone.label)) }
                    }
                }
                ProbePanel(vm, clone.id)
                MenuRow(Icons.Filled.BugReport, "Logs", enabled = hasLogs, onClick = { showLogs() }) {
                    if (hasLogs) CopyButton { showLogs() }
                }
                }
                DATA_PAGE -> {
                MenuRow(Icons.Filled.Refresh, "Update app files", enabled = busy == null, onClick = { vm.refresh(clone) }) {
                    if (refreshing) {
                        CircularProgressIndicator(
                            progress = { busy?.second ?: 0f },
                            color = VineGreen,
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
                MenuRow(
                    Icons.Filled.CleaningServices,
                    if (clearArmed) "Tap again to clear data" else "Clear data",
                    if (clearArmed) WarnAmber else LocalContentColor.current,
                    onClick = {
                        if (clearArmed) vm.clearData(clone)
                        clearArmed = !clearArmed
                    },
                )
                }
            }
        }
    }
    logText?.let { VineLogViewer(clone.label, it, onDismiss = { logText = null }) }
}

private fun probeIcon(id: ProbeId) = when (id) {
    ProbeId.BYPASS -> Icons.Filled.LockOpen
    ProbeId.LIBS -> Icons.Filled.Memory
    ProbeId.MANIFEST -> Icons.Filled.Description
    ProbeId.CLASSES -> Icons.Filled.Code
    ProbeId.RESOURCES -> Icons.Filled.Palette
    ProbeId.APP -> Icons.Filled.Apps
}

/** One icon per load stage under "Test loading": green ok, red failed, grey not run. */
@Composable
private fun ProbePanel(vm: VineViewModel, cloneId: String) {
    val state by vm.probe.collectAsState()
    val ui = state?.takeIf { it.cloneId == cloneId } ?: return
    Row(
        Modifier.padding(start = 50.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ProbeId.values().forEach { id ->
            val step = ui.report.steps.firstOrNull { it.id == id }
            val tint = when (step?.ok) {
                true -> VineGreen
                false -> DangerRed
                null -> Color.Gray.copy(alpha = 0.4f)
            }
            Icon(probeIcon(id), id.name, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

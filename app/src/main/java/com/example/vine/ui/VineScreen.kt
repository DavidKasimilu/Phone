package com.example.vine.ui

import android.graphics.BitmapFactory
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
fun VineScreen(onClose: () -> Unit, modifier: Modifier = Modifier, vm: VineViewModel = viewModel()) {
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
        VineHome(onClose, modifier, vm)
    }
}

@Composable
private fun VineHome(onClose: () -> Unit, modifier: Modifier, vm: VineViewModel) {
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

    var picker by rememberSaveable { mutableStateOf(false) }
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
                        CloneTile(vm, clone, clone.id in running) { selectedId = clone.id }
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
        Icon(Icons.Filled.Eco, null, tint = VineGreen, modifier = Modifier.size(26.dp))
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

@Composable
private fun CloneTile(vm: VineViewModel, clone: VineClone, isRunning: Boolean, onClick: () -> Unit) {
    val icon = remember(clone.id) {
        BitmapFactory.decodeFile(vm.store.iconFile(clone.id).absolutePath)?.asImageBitmap()
    }
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            if (icon != null) {
                Image(icon, null, Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)))
            } else {
                Box(Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)).background(Color.Gray.copy(alpha = 0.3f)))
            }
            // Leaf badge marks it as a Vine clone, not the original
            Box(
                Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(VineGreen),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Eco, null, tint = Color.White, modifier = Modifier.size(13.dp)) }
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

/** Icon-only action sheet for a clone: open (phase 3), rename, delete (tap twice). */
@Composable
private fun CloneActions(vm: VineViewModel, clone: VineClone, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var renaming by rememberSaveable(clone.id) { mutableStateOf(false) }
    var armed by rememberSaveable(clone.id) { mutableStateOf(false) }
    var name by rememberSaveable(clone.id) { mutableStateOf(clone.label) }
    var deepArmed by rememberSaveable(clone.id) { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (renaming) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(40) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            vm.rename(clone.id, name)
                            onDismiss()
                        }),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconButton(onClick = { renaming = false }) { Icon(Icons.Filled.Close, null) }
                        IconButton(
                            onClick = {
                                vm.rename(clone.id, name)
                                onDismiss()
                            },
                            colors = IconButtonDefaults.iconButtonColors(containerColor = VineGreen, contentColor = Color.White),
                        ) { Icon(Icons.Filled.Check, null) }
                    }
                } else {
                    Text(clone.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Opens the clone inside the Phone app (Android 14 only for now)
                        IconButton(
                            onClick = {
                                vm.open(clone) { intent ->
                                    if (intent != null) ctx.startActivity(intent)
                                    onDismiss()
                                }
                            },
                            enabled = VineEngine.runtimeSupported,
                            modifier = Modifier.size(52.dp),
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = VineGreen,
                                contentColor = Color.White,
                                disabledContainerColor = VineGreen.copy(alpha = 0.25f),
                                disabledContentColor = Color.White,
                            ),
                        ) { Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(28.dp)) }
                        IconButton(onClick = { renaming = true }) { Icon(Icons.Filled.Edit, null) }
                        // Safe test: load code + resources only
                        IconButton(onClick = { vm.probe(clone, deep = false) }) { Icon(Icons.Filled.Science, null) }
                        // Copy the clone's launch report and last crash trace
                        IconButton(onClick = {
                            vm.collectLogs(clone.id) { raw ->
                                val text = raw.ifBlank { "no logs yet" }
                                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                                cm?.setPrimaryClip(android.content.ClipData.newPlainText("vine", "Vine logs: " + clone.label + "\n" + text))
                                Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                            }
                        }) { Icon(Icons.Filled.BugReport, null) }
                        IconButton(
                            onClick = {
                                if (armed) {
                                    vm.delete(clone.id)
                                    onDismiss()
                                } else {
                                    armed = true
                                }
                            },
                            colors = if (armed) {
                                IconButtonDefaults.iconButtonColors(containerColor = Color(0xFFD32F2F), contentColor = Color.White)
                            } else {
                                IconButtonDefaults.iconButtonColors()
                            },
                        ) { Icon(Icons.Filled.Delete, null) }
                    }
                    ProbePanel(vm, clone.label, clone.id)
                    ManageRow(vm, clone)
                    SettingsRow(vm, clone)
                }
            }
        }
    }
}

private fun probeIcon(id: ProbeId) = when (id) {
    ProbeId.BYPASS -> Icons.Filled.LockOpen
    ProbeId.LIBS -> Icons.Filled.Memory
    ProbeId.MANIFEST -> Icons.Filled.Description
    ProbeId.CLASSES -> Icons.Filled.Code
    ProbeId.RESOURCES -> Icons.Filled.Palette
    ProbeId.APP -> Icons.Filled.Apps
}

/** One icon per load stage: green ok, red failed, grey not run. Copy icon puts the full report on the clipboard. */
@Composable
private fun ProbePanel(vm: VineViewModel, label: String, cloneId: String) {
    val state by vm.probe.collectAsState()
    val ui = state?.takeIf { it.cloneId == cloneId } ?: return
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        ProbeId.values().forEach { id ->
            val step = ui.report.steps.firstOrNull { it.id == id }
            val tint = when (step?.ok) {
                true -> VineGreen
                false -> Color(0xFFD32F2F)
                null -> Color.Gray.copy(alpha = 0.4f)
            }
            Icon(probeIcon(id), null, tint = tint, modifier = Modifier.size(22.dp))
        }
        if (ui.running) {
            CircularProgressIndicator(Modifier.size(18.dp), color = VineGreen, strokeWidth = 2.dp)
        } else {
            IconButton(
                onClick = {
                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("vine", ui.report.text(label)))
                    Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(32.dp),
            ) { Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.size(18.dp)) }
        }
    }
}

/** Stop the running clone, refresh its app files from the original, or wipe its data (tap twice). */
@Composable
private fun ManageRow(vm: VineViewModel, clone: VineClone) {
    val running by vm.running.collectAsState()
    val busy by vm.busy.collectAsState()
    var clearArmed by rememberSaveable(clone.id) { mutableStateOf(false) }
    val isRunning = clone.id in running
    val refreshing = busy?.first == clone.pkg
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.stop(clone) }, enabled = isRunning) { Icon(Icons.Filled.Stop, null) }
        if (refreshing) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { busy?.second ?: 0f },
                    color = VineGreen,
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                )
            }
        } else {
            IconButton(onClick = { vm.refresh(clone) }, enabled = busy == null) { Icon(Icons.Filled.Refresh, null) }
        }
        IconButton(
            onClick = {
                if (clearArmed) {
                    clearArmed = false
                    vm.clearData(clone)
                } else {
                    clearArmed = true
                }
            },
            colors = if (clearArmed) {
                IconButtonDefaults.iconButtonColors(containerColor = Color(0xFFF9A825), contentColor = Color.White)
            } else {
                IconButtonDefaults.iconButtonColors()
            },
        ) { Icon(Icons.Filled.CleaningServices, null) }
    }
}

/** Per-game choices, applied the next time one of its screens opens: direction, fullscreen, keep awake. */
@Composable
private fun SettingsRow(vm: VineViewModel, clone: VineClone) {
    var s by remember(clone.id) { mutableStateOf(vm.settings(clone.id)) }
    fun update(n: CloneSettings) {
        s = n
        vm.saveSettings(clone.id, n)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { update(s.copy(orientation = (s.orientation + 1) % 3)) }) {
            when (s.orientation) {
                1 -> Icon(Icons.Filled.StayCurrentPortrait, null, tint = VineGreen)
                2 -> Icon(Icons.Filled.StayCurrentLandscape, null, tint = VineGreen)
                else -> Icon(Icons.Filled.ScreenRotation, null)
            }
        }
        IconButton(onClick = { update(s.copy(fullscreen = !s.fullscreen)) }) {
            if (s.fullscreen) Icon(Icons.Filled.FullscreenExit, null, tint = VineGreen) else Icon(Icons.Filled.Fullscreen, null)
        }
        IconButton(onClick = { update(s.copy(keepAwake = !s.keepAwake)) }) {
            if (s.keepAwake) Icon(Icons.Filled.Visibility, null, tint = VineGreen) else Icon(Icons.Filled.VisibilityOff, null)
        }
        // Own window: the game gets its own task, so quitting cannot close the Phone app
        IconButton(onClick = { update(s.copy(ownTask = !s.ownTask)) }) {
            Icon(Icons.Filled.Layers, null, tint = if (s.ownTask) VineGreen else LocalContentColor.current)
        }
        // Engine 2 (experimental): Android loads the clone like an installed app. Applies on the next start.
        IconButton(onClick = {
            vm.stop(clone)
            update(s.copy(engine2 = !s.engine2))
        }) {
            Icon(Icons.Filled.Bolt, null, tint = if (s.engine2) Color(0xFFF9A825) else LocalContentColor.current)
        }
    }
}

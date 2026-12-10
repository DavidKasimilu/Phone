package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class BtDevice(
    val address: String,
    val name: String,
    val bonded: Boolean,
    val icon: ImageVector
)

private val BtCard = Color(0xFF1F1F22)
private val BtSub = Color(0xFF9A9A9F)
private val BtAccent = Color(0xFF8AB4F8)

private fun iconFor(device: BluetoothDevice): ImageVector {
    val major = try { device.bluetoothClass?.majorDeviceClass } catch (_: SecurityException) { null }
    return when (major) {
        BluetoothClass.Device.Major.AUDIO_VIDEO -> Icons.Filled.Headphones
        BluetoothClass.Device.Major.PHONE -> Icons.Filled.PhoneAndroid
        BluetoothClass.Device.Major.COMPUTER -> Icons.Filled.Computer
        else -> Icons.Filled.Bluetooth
    }
}

/**
 * Bluetooth, in a small popup: the on/off switch, what's connected, what's nearby to pair, and (one
 * swipe over) the devices the phone remembers. Nothing here sends you out to Android's settings
 * unless Android itself won't let an app do the job.
 */
@SuppressLint("MissingPermission")
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BluetoothDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val main = remember { Handler(Looper.getMainLooper()) }
    val adapter: BluetoothAdapter? = remember {
        try {
            (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        } catch (_: Exception) {
            null
        }
    }

    val permissions = remember {
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    fun hasPermissions() = permissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    var permitted by remember { mutableStateOf(hasPermissions()) }
    var enabled by remember { mutableStateOf(try { adapter?.isEnabled == true } catch (_: Exception) { false }) }
    var connectedAddresses by remember { mutableStateOf<Set<String>>(emptySet()) }
    var bonded by remember { mutableStateOf<List<BtDevice>>(emptyList()) }
    var found by remember { mutableStateOf<List<BtDevice>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<Set<String>>(emptySet()) }
    var offNote by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permitted = hasPermissions()
        tick++
    }
    val enableLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        enabled = try { adapter?.isEnabled == true } catch (_: Exception) { false }
        tick++
    }

    LaunchedEffect(Unit) {
        if (!permitted) permissionLauncher.launch(permissions)
    }

    fun refreshBonded() {
        if (!permitted || adapter == null) return
        bonded = try {
            adapter.bondedDevices.orEmpty().map { BtDevice(it.address, it.name ?: it.address, true, iconFor(it)) }
                .sortedBy { it.name.lowercase() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Headphones, speakers and car kits connect through these two profiles. */
    fun refreshConnected() {
        if (!permitted || adapter == null || !enabled) {
            connectedAddresses = emptySet()
            return
        }
        val seen = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        var pending = 2
        fun oneDone() {
            pending--
            if (pending == 0) main.post { connectedAddresses = seen.toSet() }
        }
        listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET).forEach { profile ->
            val asked = try {
                adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                        try {
                            proxy.connectedDevices.forEach { seen.add(it.address) }
                        } catch (_: Exception) {
                        }
                        try {
                            adapter.closeProfileProxy(p, proxy)
                        } catch (_: Exception) {
                        }
                        oneDone()
                    }

                    override fun onServiceDisconnected(p: Int) {}
                }, profile)
            } catch (_: Exception) {
                false
            }
            if (!asked) oneDone()
        }
    }

    fun startScan() {
        if (!permitted || adapter == null || !enabled) return
        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            found = emptyList()
            scanning = adapter.startDiscovery()
        } catch (_: Exception) {
            scanning = false
        }
    }

    // Live updates: devices appearing, pairing, connecting, Bluetooth switching on or off
    DisposableEffect(adapter) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                        val name = try { device?.name } catch (_: SecurityException) { null }
                        if (device != null && !name.isNullOrBlank() && device.bondState != BluetoothDevice.BOND_BONDED) {
                            if (found.none { it.address == device.address }) {
                                found = found + BtDevice(device.address, name, false, iconFor(device))
                            }
                        }
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> scanning = false
                    BluetoothAdapter.ACTION_STATE_CHANGED -> {
                        enabled = try { adapter?.isEnabled == true } catch (_: Exception) { false }
                        if (!enabled) {
                            found = emptyList()
                            scanning = false
                        }
                        tick++
                    }
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                    BluetoothDevice.ACTION_ACL_CONNECTED,
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                        busy = emptySet()
                        tick++
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
            try {
                if (permitted) adapter?.cancelDiscovery()
            } catch (_: Exception) {
            }
        }
    }

    // Reload the lists whenever something changed (and start looking for nearby devices)
    LaunchedEffect(tick, permitted, enabled) {
        refreshBonded()
        refreshConnected()
        if (permitted && enabled && tick == 0) startScan()
    }

    fun setBluetooth(on: Boolean) {
        if (adapter == null) return
        offNote = false
        if (on) {
            // Android asks "turn on Bluetooth?" in a small system box on top of the app
            try {
                enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } catch (_: Exception) {
                Toast.makeText(context, "Couldn't turn Bluetooth on", Toast.LENGTH_SHORT).show()
            }
        } else {
            try {
                @Suppress("DEPRECATION")
                adapter.disable()
            } catch (_: Exception) {
            }
            scope.launch {
                delay(1200)
                enabled = try { adapter.isEnabled } catch (_: Exception) { false }
                // Newer Android versions don't let apps switch Bluetooth off
                if (enabled) offNote = true
            }
        }
    }

    /** Connecting a paired device isn't part of Android's public API; try it, and fall back to settings. */
    fun connectTo(address: String) {
        val device = try { adapter?.getRemoteDevice(address) } catch (_: Exception) { null } ?: return
        busy = busy + address
        var asked = 0
        var succeeded = false
        listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET).forEach { profile ->
            try {
                val ok = adapter?.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                        try {
                            val m = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
                            if (m.invoke(proxy, device) == true) succeeded = true
                        } catch (_: Throwable) {
                        }
                        try {
                            adapter?.closeProfileProxy(p, proxy)
                        } catch (_: Exception) {
                        }
                    }

                    override fun onServiceDisconnected(p: Int) {}
                }, profile) == true
                if (ok) asked++
            } catch (_: Exception) {
            }
        }
        scope.launch {
            delay(3500)
            busy = busy - address
            tick++
            if (!succeeded || asked == 0) {
                Toast.makeText(context, "Android needs you to connect this one from Bluetooth settings", Toast.LENGTH_LONG).show()
                try {
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                }
            }
        }
    }

    fun pair(address: String) {
        val device = try { adapter?.getRemoteDevice(address) } catch (_: Exception) { null } ?: return
        try {
            if (adapter?.isDiscovering == true) adapter?.cancelDiscovery()
            busy = busy + address
            device.createBond() // Android shows its own pairing box
        } catch (_: Exception) {
            busy = busy - address
        }
    }

    val connectedList = bonded.filter { it.address in connectedAddresses }
    val rememberedList = bonded.filter { it.address !in connectedAddresses }
    val pager = rememberPagerState(pageCount = { 2 })

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(BtCard)
                .padding(vertical = 18.dp)
                .testTag("bluetooth_dialog")
        ) {
            // Title + switch
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Bluetooth", color = Color.White, fontSize = 20.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = enabled,
                    onCheckedChange = { setBluetooth(it) },
                    enabled = adapter != null,
                    modifier = Modifier.testTag("bluetooth_switch")
                )
            }
            if (offNote) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Android only lets the system turn Bluetooth off.",
                        color = BtSub, fontSize = 12.sp, modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        try {
                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Exception) {
                        }
                    }) { Text("Settings", fontSize = 12.sp) }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Two pages, swipe or tap: Devices | Remembered
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
                listOf("Devices", "Remembered").forEachIndexed { i, label ->
                    val selected = pager.currentPage == i
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { scope.launch { pager.animateScrollToPage(i) } }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(label, color = if (selected) BtAccent else BtSub, fontSize = 14.sp)
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .height(2.dp)
                                .width(28.dp)
                                .clip(CircleShape)
                                .background(if (selected) BtAccent else Color.Transparent)
                        )
                    }
                }
            }

            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxWidth().height(300.dp)
            ) { page ->
                when {
                    adapter == null -> EmptyNote("This device has no Bluetooth")
                    !permitted -> Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("Allow access to nearby devices to see them here.", color = BtSub, fontSize = 13.sp)
                        TextButton(onClick = { permissionLauncher.launch(permissions) }) { Text("Allow") }
                    }
                    !enabled -> EmptyNote("Bluetooth is off")
                    page == 0 -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (connectedList.isNotEmpty()) {
                            item { SectionLabel("Connected") }
                            items(connectedList, key = { "c_" + it.address }) { d ->
                                DeviceRow(d, "Connected", false, true) { /* already connected */ }
                            }
                        }
                        item {
                            SectionLabel(if (scanning) "Available · searching…" else "Available")
                        }
                        if (found.isEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (scanning) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = BtAccent)
                                        Spacer(Modifier.width(10.dp))
                                        Text("Looking for devices", color = BtSub, fontSize = 13.sp)
                                    } else {
                                        Text("No new devices found", color = BtSub, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                        TextButton(onClick = { startScan() }) { Text("Search again", fontSize = 13.sp) }
                                    }
                                }
                            }
                        } else {
                            items(found, key = { "f_" + it.address }) { d ->
                                DeviceRow(d, "Tap to pair", d.address in busy, false) { pair(d.address) }
                            }
                        }
                    }
                    else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (rememberedList.isEmpty()) {
                            item { EmptyNote("No remembered devices", Modifier.height(240.dp)) }
                        } else {
                            items(rememberedList, key = { "r_" + it.address }) { d ->
                                DeviceRow(d, "Tap to connect", d.address in busy, false) { connectTo(d.address) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyNote(text: String, modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(text, color = BtSub, fontSize = 14.sp)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        color = BtSub,
        fontSize = 12.sp,
        modifier = Modifier.padding(start = 22.dp, top = 10.dp, bottom = 4.dp)
    )
}

@Composable
private fun DeviceRow(
    device: BtDevice,
    subtitle: String,
    working: Boolean,
    connected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !working, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(device.icon, contentDescription = null, tint = if (connected) BtAccent else Color(0xFFD0D0D0), modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(device.name, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (working) "Working…" else subtitle, color = if (connected) BtAccent else BtSub, fontSize = 12.sp)
        }
        if (working) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = BtAccent)
    }
}

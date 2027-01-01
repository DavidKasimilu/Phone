package com.example.vine.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.vine.VineStorage
import com.example.vine.VineViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How much room each clone takes, and one button to delete what deleted clones left behind. */
@Composable
fun VineStorageScreen(vm: VineViewModel, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val clones by vm.clones.collectAsState()
    val busy by vm.busy.collectAsState()
    var report by remember { mutableStateOf<VineStorage.Report?>(null) }
    var loading by remember { mutableStateOf(true) }
    var armed by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    val size: (Long) -> String = { Formatter.formatShortFileSize(ctx, it) }

    BackHandler { onClose() }
    // Not while a clone is being made: its folder is not in the list yet and would look left over
    LaunchedEffect(clones, busy == null, round) {
        if (busy != null) return@LaunchedEffect
        loading = true
        if (cleaning) {
            withContext(Dispatchers.IO) { VineStorage.clean(ctx, vm.store) }
            cleaning = false
        }
        report = withContext(Dispatchers.IO) { VineStorage.scan(ctx, vm.store) }
        loading = false
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text("Storage", style = MaterialTheme.typography.titleLarge)
            }
            val current = report
            if (loading) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(32.dp))
            } else if (current == null) {
                Text("Storage could not be read", Modifier.padding(20.dp))
            } else {
                Text(
                    size(current.cloneBytes.values.sum() + current.leftoverBytes),
                    style = MaterialTheme.typography.displaySmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                LazyColumn(Modifier.weight(1f)) {
                    items(clones, key = { it.id }) { clone ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VineCloneIcon(vm, clone, 40.dp)
                            Spacer(Modifier.width(16.dp))
                            Text(clone.label, Modifier.weight(1f))
                            Text(size(current.cloneBytes[clone.id] ?: 0L))
                        }
                    }
                }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (current.leftovers.isEmpty()) {
                        Text("No leftover files")
                    } else {
                        Text("Leftovers  " + size(current.leftoverBytes))
                        Button(onClick = {
                            if (armed) {
                                cleaning = true
                                round++
                            }
                            armed = !armed
                        }) { Text(if (armed) "Tap again" else "Delete") }
                    }
                }
            }
        }
    }
}

package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled. Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3. FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.MusicTrackItem
import com.example.telecom.MusicPlaybackController
import java.util.Locale

enum class MusicFilterTab {
    ALL_SONGS,
    FAVORITES
}

/** Samsung Music style top tabs. */
private enum class MusicSection(val label: String) {
    TRACKS("Tracks"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FOLDERS("Folders"),
    FAVORITES("Favourites")
}

@Composable
fun MusicPlayerScreen(
    tracks: List<MusicTrackItem>,
    isLoading: Boolean,
    onRefreshScan: () -> Unit,
    onToggleFavorite: (MusicTrackItem) -> Unit,
    onImportAudioUris: (List<Uri>) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playbackState by MusicPlaybackController.state.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(MusicFilterTab.ALL_SONGS) }
    var section by remember { mutableStateOf(MusicSection.TRACKS) }
    var openedGroup by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderDragFraction by remember { mutableFloatStateOf(0f) }

    val hasAudioPermission = remember(tracks.size, isLoading) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onRefreshScan()
    }

    val importMp3Launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportAudioUris(uris)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasAudioPermission) {
            val perms = mutableListOf<String>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.READ_MEDIA_AUDIO)
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            audioPermissionLauncher.launch(perms.toTypedArray())
        } else if (tracks.isEmpty()) {
            onRefreshScan()
        }
    }

    BackHandler {
        if (openedGroup != null) openedGroup = null else onClose()
    }

    val isGroupSection = section == MusicSection.ALBUMS || section == MusicSection.ARTISTS || section == MusicSection.FOLDERS
    val groupRows = remember(tracks, section, searchQuery) {
        val q = searchQuery.trim().lowercase()
        val key: (MusicTrackItem) -> String = when (section) {
            MusicSection.ALBUMS -> { t -> t.album.ifBlank { "Unknown album" } }
            MusicSection.ARTISTS -> { t -> t.artist.ifBlank { "Unknown artist" } }
            else -> { t -> t.folderName.ifBlank { "Unknown folder" } }
        }
        tracks.groupBy(key)
            .map { (name, list) -> Triple(name, list.size, list.first()) }
            .filter { q.isEmpty() || it.first.lowercase().contains(q) }
            .sortedBy { it.first.lowercase() }
    }

    val favoriteCount = remember(tracks) { tracks.count { it.isFavorite } }

    val filteredTracks = remember(tracks, selectedTab, searchQuery, section, openedGroup) {
        val tabBase = when (selectedTab) {
            MusicFilterTab.ALL_SONGS -> tracks
            MusicFilterTab.FAVORITES -> tracks.filter { it.isFavorite }
        }
        val group = openedGroup
        val base = if (group == null) tabBase else when (section) {
            MusicSection.ALBUMS -> tabBase.filter { it.album == group }
            MusicSection.ARTISTS -> tabBase.filter { it.artist == group }
            MusicSection.FOLDERS -> tabBase.filter { it.folderName == group }
            else -> tabBase
        }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            base
        } else {
            base.filter {
                it.title.lowercase().contains(q) ||
                        it.artist.lowercase().contains(q) ||
                        it.folderName.lowercase().contains(q) ||
                        it.album.lowercase().contains(q)
            }
        }
    }

    val currentTrack = remember(playbackState.currentTrack, tracks) {
        val active = playbackState.currentTrack ?: return@remember tracks.firstOrNull()
        tracks.find { it.id == active.id } ?: active
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("clone_space_music_player_screen")
    ) {
        // Header: back, title, two quiet actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("music_player_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Music",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { importMp3Launcher.launch(arrayOf("audio/*")) },
                modifier = Modifier.testTag("music_import_mp3_btn")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Import", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(
                onClick = onRefreshScan,
                modifier = Modifier.testTag("music_rescan_device_btn")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Scan device", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Search and sections
        com.example.ui.components.XenoSearchBar(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            placeholder = "Search",
            inputTestTag = "music_search_input",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MusicSection.entries.forEach { tab ->
                val selected = section == tab
                Text(
                    text = if (tab == MusicSection.TRACKS) "Songs" else if (tab == MusicSection.FAVORITES) "Favourites" else tab.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.small)
                        .clickable {
                            section = tab
                            openedGroup = null
                            selectedTab = if (tab == MusicSection.FAVORITES) MusicFilterTab.FAVORITES else MusicFilterTab.ALL_SONGS
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag(
                            when (tab) {
                                MusicSection.TRACKS -> "music_tab_all"
                                MusicSection.FAVORITES -> "music_tab_favorites"
                                else -> "music_tab_${tab.name.lowercase()}"
                            }
                        )
                )
            }
        }

        // Main Track List Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (isLoading) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                }
            } else if (isGroupSection && openedGroup == null) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("music_groups_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    itemsIndexed(items = groupRows, key = { _, row -> "grp_${section.name}_${row.first}" }) { _, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { openedGroup = row.first }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = row.first,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (row.second == 1) "1 song" else "${row.second} songs",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else if (filteredTracks.isEmpty()) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp)
                        .align(Alignment.Center)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = when {
                                selectedTab == MusicFilterTab.FAVORITES -> "No favourites"
                                searchQuery.isNotBlank() -> "No matches"
                                else -> "No music"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = if (selectedTab == MusicFilterTab.FAVORITES) "Tap the heart on a song." else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    if (!hasAudioPermission) {
                                        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
                                        } else {
                                            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                                        }
                                        audioPermissionLauncher.launch(perms)
                                    } else {
                                        onRefreshScan()
                                    }
                                },
                                modifier = Modifier.testTag("empty_scan_mp3_btn")
                            ) {
                                Text("Scan")
                            }

                            FilledTonalButton(
                                onClick = { importMp3Launcher.launch(arrayOf("audio/*")) },
                                modifier = Modifier.testTag("empty_import_mp3_btn")
                            ) {
                                Text("Import")
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                            FilledTonalButton(
                                onClick = {
                                    try {
                                        val intent = Intent(
                                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        try {
                                            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                        } catch (_: Exception) {}
                                    }
                                }
                            ) {
                                Text("Allow folder access", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("music_tracks_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    itemsIndexed(
                        items = filteredTracks,
                        key = { _, item -> item.id }
                    ) { index, item ->
                        val isCurrentTrack = playbackState.currentTrack?.id == item.id
                        val isTrackPlaying = isCurrentTrack && playbackState.isPlaying

                        MusicTrackRowCard(
                            track = item,
                            index = index + 1,
                            isCurrentTrack = isCurrentTrack,
                            isPlaying = isTrackPlaying,
                            onPlayClick = {
                                if (isCurrentTrack) {
                                    MusicPlaybackController.togglePlayPause(context)
                                } else {
                                    MusicPlaybackController.playTrack(context, item, filteredTracks)
                                }
                            },
                            onToggleFavorite = { onToggleFavorite(item) }
                        )
                    }
                }
            }
        }

        // Persistent Bottom Now Playing Deck (Play/Pause, Next, Previous, Seek, Favourite)
        NowPlayingControlDeck(
            currentTrack = currentTrack,
            isPlaying = playbackState.isPlaying,
            currentPositionMs = playbackState.currentPositionMs,
            durationMs = playbackState.durationMs.coerceAtLeast(currentTrack?.durationMs ?: 0L),
            isRepeatOne = playbackState.isRepeatOne,
            isShuffle = playbackState.isShuffle,
            isDraggingSlider = isDraggingSlider,
            sliderDragFraction = sliderDragFraction,
            onSliderDragChange = { dragging, fraction ->
                isDraggingSlider = dragging
                sliderDragFraction = fraction
            },
            onSeekTo = { targetMs ->
                MusicPlaybackController.seekTo(targetMs)
            },
            onPlayPause = {
                if (playbackState.currentTrack == null && currentTrack != null) {
                    MusicPlaybackController.playTrack(context, currentTrack, filteredTracks.ifEmpty { tracks })
                } else {
                    MusicPlaybackController.togglePlayPause(context)
                }
            },
            onNext = { MusicPlaybackController.playNext(context) },
            onPrevious = { MusicPlaybackController.playPrevious(context) },
            onToggleFavorite = {
                currentTrack?.let { onToggleFavorite(it) }
            },
            onToggleRepeat = { MusicPlaybackController.toggleRepeatOne() },
            onToggleShuffle = { MusicPlaybackController.toggleShuffle() }
        )
    }
}

@Composable
private fun MusicTrackRowCard(
    track: MusicTrackItem,
    index: Int,
    isCurrentTrack: Boolean,
    isPlaying: Boolean,
    onPlayClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onPlayClick)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
            .testTag("music_track_row_$index"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrentTrack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (track.durationMs > 0L) "${track.artist}  ·  ${formatMusicDuration(track.durationMs)}" else track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isCurrentTrack && isPlaying) {
            Icon(
                imageVector = Icons.Filled.GraphicEq,
                contentDescription = "Playing",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.testTag("music_track_fav_btn_$index")
        ) {
            Icon(
                imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = if (track.isFavorite) "Remove from favourites" else "Add to favourites",
                tint = if (track.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun NowPlayingControlDeck(
    currentTrack: MusicTrackItem?,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    isRepeatOne: Boolean,
    isShuffle: Boolean,
    isDraggingSlider: Boolean,
    sliderDragFraction: Float,
    onSliderDragChange: (Boolean, Float) -> Unit,
    onSeekTo: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val computedFraction = (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val activeSliderValue = if (isDraggingSlider) sliderDragFraction else computedFraction
    val colors = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = colors.surfaceContainer,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("music_now_playing_deck")
    ) {
        if (!expanded) {
            Column(modifier = Modifier.clickable { expanded = true }) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { computedFraction },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentTrack?.title ?: "Not playing",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (currentTrack != null) {
                            Text(
                                text = currentTrack.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onPlayPause,
                        modifier = Modifier.testTag("music_mini_play_pause_btn")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = colors.onSurface
                        )
                    }
                    IconButton(onClick = onNext) {
                        Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = colors.onSurface)
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.outlineVariant)
                        .clickable { expanded = false }
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentTrack?.title ?: "Not playing",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (currentTrack != null) {
                            Text(
                                text = currentTrack.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    val isFav = currentTrack?.isFavorite == true
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("music_deck_favorite_btn")
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = if (isFav) "Remove from favourites" else "Add to favourites",
                            tint = if (isFav) colors.primary else colors.onSurfaceVariant
                        )
                    }
                }

                Slider(
                    value = activeSliderValue,
                    onValueChange = { frac -> onSliderDragChange(true, frac) },
                    onValueChangeFinished = {
                        onSeekTo((sliderDragFraction * safeDuration).toLong())
                        onSliderDragChange(false, sliderDragFraction)
                    },
                    enabled = currentTrack != null,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.primary,
                        activeTrackColor = colors.primary,
                        inactiveTrackColor = colors.surfaceContainerHighest
                    )
                )
                val shownPos = if (isDraggingSlider) (sliderDragFraction * safeDuration).toLong() else currentPositionMs
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatMusicDuration(shownPos), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    Text(formatMusicDuration(durationMs), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onToggleShuffle, modifier = Modifier.testTag("music_deck_shuffle_btn")) {
                        Icon(
                            Icons.Filled.Shuffle, contentDescription = "Shuffle",
                            tint = if (isShuffle) colors.primary else colors.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onPrevious, modifier = Modifier.testTag("music_deck_previous_btn")) {
                        Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", tint = colors.onSurface)
                    }
                    androidx.compose.material3.FilledIconButton(
                        onClick = onPlayPause,
                        modifier = Modifier.size(56.dp).testTag("music_deck_play_pause_btn")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.testTag("music_deck_next_btn")) {
                        Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = colors.onSurface)
                    }
                    IconButton(onClick = onToggleRepeat, modifier = Modifier.testTag("music_deck_repeat_btn")) {
                        Icon(
                            imageVector = if (isRepeatOne) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                            contentDescription = "Repeat",
                            tint = if (isRepeatOne) colors.primary else colors.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun formatMusicDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

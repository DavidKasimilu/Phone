package com.example.ui.screens

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.DrawerEntry
import com.example.ui.components.DrawerSection
import com.example.ui.components.EmptyState
import com.example.ui.components.XenoSearchBar
import com.example.ui.components.pressScale
import com.example.ui.theme.Spacing
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem

/**
 * Phase 4 · the "Apps" destination.
 *
 * A full-screen, searchable launcher that replaces the floating button + modal as the way to reach
 * clones, Vine and tools. It is built from the same [DrawerSection]s the old drawer used, so new
 * clones / tools appear here automatically with no extra wiring.
 */
@Composable
fun AppsScreen(
    sections: List<DrawerSection>,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()

    // While searching, flatten everything into one untitled result list.
    val visibleSections = remember(sections, q) {
        if (q.isEmpty()) {
            sections
        } else {
            listOf(
                DrawerSection(
                    title = null,
                    entries = sections.flatMap { it.entries }.filter { it.label.contains(q, ignoreCase = true) }
                )
            )
        }
    }
    val hasResults = visibleSections.any { it.entries.isNotEmpty() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("apps_screen")
    ) {
        XenoSearchBar(
            query = query,
            onQueryChange = { query = it },
            placeholder = "Search apps",
            inputTestTag = "search_apps_input",
            modifier = Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.sm)
        )

        if (!hasResults) {
            EmptyState(
                icon = Icons.Filled.Search,
                title = "No apps match \"$q\"",
                subtitle = "Try a different name.",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 84.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                visibleSections.forEach { section ->
                    if (!section.title.isNullOrBlank()) {
                        item(
                            key = "title_${section.title}",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(start = Spacing.sm, top = Spacing.lg, bottom = Spacing.xs)
                            )
                        }
                    }
                    items(section.entries, key = { "${section.title}_${it.key}" }) { entry ->
                        AppTile(entry)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(entry: DrawerEntry) {
    val press = remember { MutableInteractionSource() }
    var menuOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(press)
                .clip(MaterialTheme.shapes.medium)
                .combinedClickable(
                    interactionSource = press,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = entry.onClick,
                    onLongClick = if (entry.menu.isNotEmpty()) ({ menuOpen = true }) else null
                )
                .padding(vertical = Spacing.sm, horizontal = Spacing.xs)
                .testTag("apps_tile_${entry.key}")
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                entry.icon(56.dp)
                if (entry.badge > 0) {
                    Badge(modifier = Modifier.offset(x = 6.dp, y = (-4).dp)) {
                        Text(
                            text = if (entry.badge > 99) "99+" else entry.badge.toString(),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                if (entry.running) {
                    // Open in the background
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(14.dp)
                            .background(colors.background, CircleShape)
                            .padding(3.dp)
                            .background(colors.primary, CircleShape)
                    )
                }
            }
            Text(
                text = entry.label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs + 2.dp)
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            entry.menu.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = item.label,
                            color = if (item.destructive) colors.error else colors.onSurface
                        )
                    },
                    onClick = {
                        menuOpen = false
                        item.onClick()
                    }
                )
            }
        }
    }
}

package com.example.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class FloatingMenuItem(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

/**
 * Small floating circle with a three-dot menu. It replaces the toolbar of the full-screen apps
 * (WhatsApp, Instagram, YouTube, Facebook, Discord...) so the page gets the whole screen.
 * Starts at the top right, can be dragged anywhere, snaps to the nearest side and remembers its spot.
 */
@Composable
fun FloatingMenuButton(
    items: List<FloatingMenuItem>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("xeno_floating_menu", Context.MODE_PRIVATE) }
    var menuOpen by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val sizePx = with(density) { 40.dp.toPx() }
        val marginPx = with(density) { 8.dp.toPx() }
        val maxX = (constraints.maxWidth - sizePx - marginPx).coerceAtLeast(marginPx)
        val maxY = (constraints.maxHeight - sizePx - marginPx).coerceAtLeast(marginPx)

        val startLeft = remember { prefs.getBoolean("left", false) }
        val startYFrac = remember { prefs.getFloat("y_frac", 0f) }

        val animX = remember { Animatable(if (startLeft) marginPx else maxX) }
        var y by remember { mutableFloatStateOf((maxY * startYFrac).coerceIn(marginPx, maxY)) }
        var dragging by remember { mutableStateOf(false) }

        LaunchedEffect(maxX, maxY) {
            y = y.coerceIn(marginPx, maxY)
            animX.snapTo(animX.value.coerceIn(marginPx, maxX))
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(animX.value.roundToInt(), y.roundToInt()) }
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .alpha(if (dragging || menuOpen) 1f else 0.62f)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color(0xFF1E1E1E))
                    .pointerInput(maxX, maxY) {
                        detectDragGestures(
                            onDragStart = { dragging = true },
                            onDragEnd = {
                                dragging = false
                                val toLeft = animX.value < maxX / 2f
                                scope.launch { animX.animateTo(if (toLeft) marginPx else maxX, tween(160)) }
                                prefs.edit()
                                    .putBoolean("left", toLeft)
                                    .putFloat("y_frac", if (maxY > 0f) (y / maxY).coerceIn(0f, 1f) else 0f)
                                    .apply()
                            },
                            onDragCancel = { dragging = false },
                            onDrag = { change, drag ->
                                change.consume()
                                y = (y + drag.y).coerceIn(marginPx, maxY)
                                scope.launch { animX.snapTo((animX.value + drag.x).coerceIn(marginPx, maxX)) }
                            }
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { menuOpen = true }
                    .testTag("floating_menu_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Menu", tint = Color.White, modifier = Modifier.size(22.dp))
            }

            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                items.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.label) },
                        leadingIcon = { Icon(item.icon, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            item.onClick()
                        }
                    )
                }
            }
        }
    }
}

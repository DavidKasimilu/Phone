package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Google Photos style photo viewer top bar: back arrow, date over time, and a 3-dot menu.
 * The photo viewer has no share / edit / add-to actions; Delete lives only in the 3-dot menu.
 */
@Composable
fun PhotoViewerTopBar(
    dateMillis: Long,
    onBack: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    // Camera photos store milliseconds, MediaStore stores seconds
    val millis = if (dateMillis in 1..99_999_999_999L) dateMillis * 1000L else dateMillis
    val dateText = remember(millis) { SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(millis)) }
    val timeText = remember(millis) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis)) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black)
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag("photo_viewer_top_bar"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("close_photo_viewer_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color(0xFFE2E2E2)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "$dateText  \u203A",
                fontSize = 19.sp,
                color = Color(0xFFE2E2E2),
                textAlign = TextAlign.Center
            )
            Text(
                text = timeText,
                fontSize = 14.sp,
                color = Color(0xFFC6C6C6),
                textAlign = TextAlign.Center
            )
        }
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.testTag("photo_viewer_more_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More options",
                    tint = Color(0xFFE2E2E2)
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                shape = RoundedCornerShape(24.dp),
                containerColor = Color(0xFF2A2A2A)
            ) {
                if (onDelete != null) {
                    DropdownMenuItem(
                        text = { Text("Delete", fontSize = 17.sp, color = Color(0xFFFF6B6B)) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                        modifier = Modifier.testTag("delete_photo_btn")
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text("No actions available", fontSize = 16.sp, color = Color(0xFFC6C6C6)) },
                        enabled = false,
                        onClick = {}
                    )
                }
            }
        }
    }
}

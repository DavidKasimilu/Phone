package com.example.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val UtilityBg = Color(0xFF131313)
internal val UtilitySurface = Color(0xFF1F1F1F)
internal val UtilitySurfaceHigh = Color(0xFF2A2A2A)

/** The utility apps are always dark so dialogs, sheets and pickers match in light and dark system themes. */
private val UtilityColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF94A3B8),
    secondaryContainer = Color(0xFF3A3A3A),
    onSecondaryContainer = Color(0xFFE6E6E6),
    background = UtilityBg,
    onBackground = Color(0xFFE6E6E6),
    surface = UtilitySurface,
    onSurface = Color(0xFFE6E6E6),
    surfaceVariant = UtilitySurfaceHigh,
    onSurfaceVariant = Color(0xFFC6C6C6),
    surfaceContainerLowest = UtilityBg,
    surfaceContainerLow = Color(0xFF1B1B1B),
    surfaceContainer = Color(0xFF222222),
    surfaceContainerHigh = Color(0xFF2A2A2A),
    surfaceContainerHighest = Color(0xFF353535),
    outline = Color(0xFF444444),
    error = Color(0xFFF2B8B5)
)

@Composable
internal fun UtilityTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = UtilityColorScheme, content = content)
}

@Composable
internal fun UtilityTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color(0xFFE6E6E6)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            color = Color(0xFFE6E6E6),
            fontSize = 22.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        actions()
    }
}

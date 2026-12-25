package com.example.vine.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/** Small enough to paste in one go; a longer section is offered in numbered parts. */
private const val PART_SIZE = 6000

private class LogPart(val name: String, val text: String)

/** Cuts the log at its "== " headings, then cuts long sections at line ends. */
private fun logParts(log: String): List<LogPart> {
    val sections = ArrayList<Pair<String, StringBuilder>>()
    log.lineSequence().forEach { line ->
        if (line.startsWith("== ")) {
            sections.add(line.removePrefix("== ").substringBefore(" (") to StringBuilder())
        } else if (line.isNotBlank()) {
            if (sections.isEmpty()) sections.add("log" to StringBuilder())
            sections.last().second.append(line).append('\n')
        }
    }
    return sections.filter { it.second.isNotEmpty() }.flatMap { (name, body) ->
        val parts = ArrayList<StringBuilder>()
        body.toString().trimEnd().lineSequence().forEach { line ->
            val piece = line.take(PART_SIZE - 1)
            if (parts.isEmpty() || parts.last().length + piece.length + 1 > PART_SIZE) parts.add(StringBuilder())
            parts.last().append(piece).append('\n')
        }
        parts.mapIndexed { i, text ->
            LogPart(if (parts.size == 1) name else "$name (${i + 1} of ${parts.size})", text.toString().trimEnd())
        }
    }
}

/**
 * The log of one clone, one section per row. The icon copies that section; tapping the row
 * opens it, where any piece of the text can be selected.
 */
@Composable
internal fun VineLogViewer(label: String, log: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val parts = remember(log) { logParts(log) }
    var open by remember(log) { mutableStateOf<String?>(null) }

    fun copy(part: LogPart) = copyText(ctx, "Vine logs: " + label + "\n== " + part.name + "\n" + part.text)

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("$label logs", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { copyText(ctx, "Vine logs: " + label + "\n" + log) }, enabled = parts.isNotEmpty()) {
                        Text("Copy all")
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                if (parts.isEmpty()) {
                    Text("No logs yet", modifier = Modifier.padding(8.dp))
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                    items(parts, key = { it.name }) { part ->
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { open = if (open == part.name) null else part.name }
                                    .padding(start = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                    Text(part.name, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "${part.text.length} characters",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { copy(part) }) {
                                    Icon(Icons.Filled.ContentCopy, "Copy " + part.name, modifier = Modifier.size(20.dp))
                                }
                            }
                            if (open == part.name) {
                                SelectionContainer {
                                    Text(
                                        part.text,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        lineHeight = 13.sp,
                                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

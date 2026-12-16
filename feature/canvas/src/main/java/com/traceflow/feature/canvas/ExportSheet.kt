package com.traceflow.feature.canvas

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.ExportFormat
import com.traceflow.core.domain.model.LayerType
import com.traceflow.ui.components.checkerboard
import com.traceflow.ui.glass.GlassDialog
import com.traceflow.ui.glass.LiquidSwitch
import com.traceflow.ui.glass.LocalGlassDialogClose
import com.traceflow.ui.glass.liquidClickable
import com.traceflow.ui.glass.liquidToggleable
import com.traceflow.ui.theme.TfColors

/**
 * Export as a glass sheet: a preview of exactly what will be saved, PNG or JPG, transparent background
 * (PNG only), and a plain note when reference layers are being left out, as they are by default.
 */
@Composable
fun ExportSheet(
    state: EditorUiState,
    preview: (transparent: Boolean) -> ImageBitmap?,
    onExport: (ExportFormat, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var format by remember { mutableStateOf(ExportFormat.PNG) }
    var transparent by remember { mutableStateOf(false) }
    val clear = format.transparent(transparent)
    val image = remember(clear, state.revision) { preview(clear) }
    val hiddenRefs = state.layers.count { it.type == LayerType.REFERENCE && it.excludeFromExport }

    GlassDialog(onDismissRequest = onDismiss) {
        val close = LocalGlassDialogClose.current
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Export", style = MaterialTheme.typography.titleLarge, color = TfColors.Text)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .checkerboard(),
                contentAlignment = Alignment.Center,
            ) {
                image?.let {
                    Image(
                        it,
                        "Preview of the exported image",
                        Modifier.fillMaxSize().padding(10.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExportFormat.entries.forEach { f ->
                    FormatChip(f, selected = f == format, modifier = Modifier.weight(1f)) { format = f }
                }
            }
            Row(
                Modifier.liquidToggleable(clear, enabled = format == ExportFormat.PNG) { transparent = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Transparent background", style = MaterialTheme.typography.bodyLarge, color = TfColors.Text)
                    Text(
                        if (format == ExportFormat.JPEG) JPEG_NOTE else PNG_NOTE,
                        style = MaterialTheme.typography.bodySmall,
                        color = TfColors.TextMuted,
                    )
                }
                LiquidSwitch(checked = clear, onCheckedChange = null, enabled = format == ExportFormat.PNG)
            }
            if (hiddenRefs > 0) {
                Text(
                    (if (hiddenRefs == 1) "1 reference photo is" else "$hiddenRefs reference photos are") +
                        " left out. To include one, turn on “Include in export” for it in Layers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TfColors.TextMuted,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    onClick = { close(onDismiss) },
                    modifier = Modifier.weight(1f),
                ) { Text("Cancel", color = TfColors.TextMuted) }
                Button(
                    onClick = { close { onExport(format, clear) } },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = TfColors.Accent,
                            contentColor = TfColors.OnAccent,
                        ),
                    modifier = Modifier.weight(1.4f),
                ) { Text("Save to Gallery") }
            }
        }
    }
}

@Composable
private fun FormatChip(
    format: ExportFormat,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) TfColors.AccentSoft else TfColors.LensFill)
            .liquidClickable(onClick = onClick)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            }.padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            format.label,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) TfColors.Accent else TfColors.Text,
        )
        Text(
            if (format == ExportFormat.PNG) "Lossless" else "Small file",
            style = MaterialTheme.typography.labelSmall,
            color = TfColors.TextMuted,
        )
    }
}

private const val JPEG_NOTE = "JPG can't be transparent"
private const val PNG_NOTE = "No paper colour behind your lines"

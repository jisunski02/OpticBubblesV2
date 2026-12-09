package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The blank sheet as it will print, so a teacher can check it before handing it out. */
@Composable
fun SheetPreviewScreen(
    spec: SheetSpec, fileName: String, previewer: SheetPreviewer, exporter: SheetExporter, onBack: () -> Unit,
    /** An answer key's right answers to show filled in on the sheet; empty shows the blank sheet that gets printed. */
    shaded: Map<Int, Set<Int>> = emptyMap(),
) {
    val header = LocalSheetHeader.current
    // null while drawing; an empty list means this platform can't preview.
    val pages by produceState<List<ImageBitmap>?>(null, spec, header, shaded) { value = withContext(Dispatchers.Default) { previewer.render(spec, header, shaded) } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        topBar = { OpticTopBar(if (shaded.isEmpty()) "Sheet preview" else "Answer key preview", subtitle = if (shaded.isEmpty()) spec.summary else "${spec.summary} · right answers filled in", onBack = onBack) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Print at 100% (\"Actual size\"), not \"Fit to page\". Pinch to zoom.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { exporter.export(spec, fileName, header) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Icon(Icons.Rounded.Share, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Share or print PDF")
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())) {
            val shown = pages
            when {
                shown == null -> Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // A page-shaped placeholder with a light sweeping across it, until the real sheet is drawn.
                    ShimmerPage()
                    Text("Drawing your sheet…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                shown.isEmpty() -> Text("Preview isn't available on this device.", Modifier.padding(24.dp))
                else -> ZoomableImages(shown, "Answer sheet, ${spec.summary}")
            }
        }
    }
}

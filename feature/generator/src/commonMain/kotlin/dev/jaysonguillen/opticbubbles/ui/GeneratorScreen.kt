package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec

/** Makes the generator store and collects it; the screen itself is stateless. */
@Composable
fun GeneratorHost(exporter: SheetExporter, onPreview: (SheetSpec, String) -> Unit, onSettings: () -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("sheetGenerator") { scope -> SheetGeneratorStore(scope) }
    val state by store.state.collectAsState()
    GeneratorScreen(state, store::onIntent, exporter, onPreview, onSettings, onBack)
}

@Composable
fun GeneratorScreen(
    state: SheetGeneratorState, onIntent: (SheetGeneratorIntent) -> Unit,
    exporter: SheetExporter, onPreview: (SheetSpec, String) -> Unit, onSettings: () -> Unit, onBack: () -> Unit,
) {
    val spec = state.spec
    val header = LocalSheetHeader.current
    val fileName = state.fileName

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpticTopBar(
                "Blank answer sheet", subtitle = spec?.summary, onBack = onBack,
                actions = { IconButton(onClick = onSettings) { Icon(Icons.Rounded.Tune, contentDescription = "Sheet settings") } },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        enabled = spec != null,
                        onClick = { spec?.let { onPreview(it, fileName!!) } },
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) {
                        Icon(Icons.Rounded.Visibility, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Preview")
                    }
                    Button(
                        enabled = spec != null,
                        onClick = { spec?.let { exporter.export(it, fileName!!, header) } },
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create PDF")
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AppCard { Column(Modifier.padding(16.dp)) { SpecPicker(state.questionsText, { onIntent(SheetGeneratorIntent.ChangeQuestions(it)) }, state.choices, { onIntent(SheetGeneratorIntent.ChangeChoices(it)) }) } }
            AppCard(container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f), border = null) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text(
                        "Print at 100% scale (\"Actual size\"), not \"Fit to page\". The four corner squares must stay square so the scanner can find the sheet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
        }
    }
}

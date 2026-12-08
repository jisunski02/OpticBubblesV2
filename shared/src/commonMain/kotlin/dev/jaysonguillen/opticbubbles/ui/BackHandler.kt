package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.Composable

/** System back press; no-op where the platform has no back gesture hook yet. */
@Composable
expect fun BackHandler(enabled: Boolean, onBack: () -> Unit)

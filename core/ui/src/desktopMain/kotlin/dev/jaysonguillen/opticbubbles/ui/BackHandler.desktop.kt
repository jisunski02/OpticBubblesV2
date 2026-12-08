package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.Composable

/** A desktop window has no back gesture; every screen has its own on-screen back button. */
@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

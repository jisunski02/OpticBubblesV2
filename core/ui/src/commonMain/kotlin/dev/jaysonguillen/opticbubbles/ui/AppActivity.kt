package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Whether the app is on screen right now: false while the window is minimized (desktop) or the app is in the background (phones). Screens that keep
 * asking the server for fresh information, such as who is online, stop while it is false and catch up when it turns true again.
 */
val LocalAppActive = staticCompositionLocalOf { true }

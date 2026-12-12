package com.samuel.wifidataguard

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Pal {
    val Bg = Color(0xFF0B1220)
    val NavBg = Color(0xFF0F1A2E)
    val Card = Color(0xFF131C2E)
    val CardAlt = Color(0xFF1A2540)
    val Track = Color(0xFF243250)
    val Cyan = Color(0xFF22D3EE)
    val Amber = Color(0xFFFBBF24)
    val Red = Color(0xFFF87171)
    val Green = Color(0xFF34D399)
    val Text = Color(0xFFE5ECF6)
    val Muted = Color(0xFF8EA0BC)
}

@Composable
fun WifiGuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pal.Cyan,
            onPrimary = Pal.Bg,
            secondary = Pal.Amber,
            background = Pal.Bg,
            onBackground = Pal.Text,
            surface = Pal.Card,
            onSurface = Pal.Text,
            surfaceVariant = Pal.CardAlt,
            onSurfaceVariant = Pal.Muted,
            error = Pal.Red,
        ),
        content = content,
    )
}

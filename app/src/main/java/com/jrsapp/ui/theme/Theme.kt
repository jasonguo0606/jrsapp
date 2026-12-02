package com.jrsapp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = JrsColors.Accent,
    onPrimary = JrsColors.OnAccent,
    secondary = JrsColors.Accent,
    background = JrsColors.Background,
    surface = JrsColors.Card,
    onBackground = JrsColors.TextPrimary,
    onSurface = JrsColors.TextPrimary,
    outline = JrsColors.Outline,
    error = JrsColors.Error
)

@Composable
fun JrsAppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}

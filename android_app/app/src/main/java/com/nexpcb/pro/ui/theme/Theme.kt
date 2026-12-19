package com.nexpcb.pro.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = PrimaryCyan,
    secondary = AccentGreen,
    tertiary = AccentPurple,
    background = BgDark,
    surface = BgCard,
    onPrimary = BgDark,
    onSecondary = BgDark,
    onTertiary = TextMain,
    onBackground = TextMain,
    onSurface = TextMain
)

@Composable
fun PocketTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
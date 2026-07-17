package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Cal AI operates entirely in a premium, high-contrast dark theme
private val DarkColorScheme = darkColorScheme(
    primary = CalAILime,
    onPrimary = Color.Black,
    secondary = CalAIGreen,
    onSecondary = Color.White,
    tertiary = CalAIIndigo,
    onTertiary = Color.White,
    background = CalAIBlack,
    onBackground = Color.White,
    surface = CalAICard,
    onSurface = Color.White,
    surfaceVariant = CalAISurface,
    onSurfaceVariant = Color.White,
    outline = CalAIBorder
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true, // Force premium dark layout for perfect Cal AI alignment
    dynamicColor: Boolean = false, // Disable dynamic colors to enforce the custom brand identity
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}



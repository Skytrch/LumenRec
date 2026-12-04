package com.lumenrec.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Paleta derivada das imagens de referência: violeta neon, branco luminoso e floresta roxa. */
val Accents = listOf(
    Color(0xFFB388FF) to "Violeta",
    Color(0xFF64E3FF) to "Ciano",
    Color(0xFFFF6AD5) to "Magenta",
)

@Composable
fun LumenTheme(accent: Color, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF14002B),
            secondary = Color(0xFFD9C8FF),
            background = Color(0xFF0A0612),
            onBackground = Color(0xFFF1EAFF),
            surface = Color(0xFF140C22),
            onSurface = Color(0xFFF1EAFF),
            surfaceVariant = Color(0xFF221536),
            onSurfaceVariant = Color(0xFFC9B8E8),
            outline = Color(0xFF6B5494),
            error = Color(0xFFFF6B8A),
        ),
        content = content,
    )
}

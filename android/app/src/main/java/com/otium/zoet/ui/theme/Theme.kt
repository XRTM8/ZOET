package com.otium.zoet.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ZoetBackground = Color(0xFF000000)
val ZoetSurface = Color(0xFF0A0A0A)
val ZoetSurfaceVariant = Color(0xFF161616)
val ZoetBorder = Color(0xFF222222)
val ZoetPrimary = Color(0xFFFFFFFF)
val ZoetOnPrimary = Color(0xFF000000)
val ZoetTextPrimary = Color(0xFFF5F5F5)
val ZoetTextSecondary = Color(0xFF8E8E93)
val ZoetError = Color(0xFFFF453A)

private val ZoetColorScheme = darkColorScheme(
    primary = ZoetPrimary,
    onPrimary = ZoetOnPrimary,
    secondary = ZoetPrimary,
    onSecondary = ZoetOnPrimary,
    secondaryContainer = ZoetSurfaceVariant,
    onSecondaryContainer = ZoetPrimary,
    background = ZoetBackground,
    onBackground = ZoetTextPrimary,
    surface = ZoetSurface,
    onSurface = ZoetTextPrimary,
    surfaceVariant = ZoetSurfaceVariant,
    onSurfaceVariant = ZoetTextSecondary,
    outline = ZoetBorder,
    error = ZoetError
)

@Composable
fun ZoetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ZoetColorScheme,
        content = content
    )
}

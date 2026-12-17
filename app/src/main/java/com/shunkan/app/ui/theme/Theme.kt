package com.shunkan.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.shunkan.app.data.AppAccentColor

@Composable
fun ShunkanTheme(
    darkTheme: Boolean,
    accentColor: AppAccentColor = AppAccentColor.SAGE,
    content: @Composable () -> Unit
) {
    val primary = Color(if (darkTheme) accentColor.darkPrimaryHex else accentColor.lightPrimaryHex)
    val onPrimary = Color(if (darkTheme) accentColor.darkOnPrimaryHex else accentColor.lightOnPrimaryHex)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primary.copy(alpha = 0.18f),
            onPrimaryContainer = primary,
            secondary = primary,
            onSecondary = onPrimary,
            secondaryContainer = Color(0xFF1F1F24),
            onSecondaryContainer = Color(0xFFEDEDEF),
            background = Color(0xFF09090B),
            onBackground = Color(0xFFF4F4F5),
            surface = Color(0xFF121215),
            onSurface = Color(0xFFF4F4F5),
            surfaceVariant = Color(0xFF19191D),
            onSurfaceVariant = Color(0xFFA1A1AA),
            outline = Color(0xFF27272C),
            outlineVariant = Color(0xFF1E1E23)
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primary.copy(alpha = 0.14f),
            onPrimaryContainer = primary,
            secondary = primary,
            onSecondary = onPrimary,
            secondaryContainer = Color(0xFFE7E7E4),
            onSecondaryContainer = Color(0xFF18181B),
            background = Color(0xFFF6F6F3),
            onBackground = Color(0xFF141416),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF141416),
            surfaceVariant = Color(0xFFECECE8),
            onSurfaceVariant = Color(0xFF52525B),
            outline = Color(0xFFD4D4CE),
            outlineVariant = Color(0xFFE4E4DE)
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}

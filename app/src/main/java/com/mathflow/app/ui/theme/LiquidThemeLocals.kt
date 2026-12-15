package com.mathflow.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

@Immutable
data class LiquidVisualPalette(
    val isDark: Boolean,
    val isAmoled: Boolean,
    val cardSurface: Color,
    val actionSurface: Color,
    val modalSurface: Color,
    val displaySurface: Color,
    val cardBorder: Brush
)

typealias LiquidGlassTokens = LiquidVisualPalette

val LocalLiquidPalette = staticCompositionLocalOf<LiquidVisualPalette?> { null }

@Composable
fun rememberLiquidVisualPalette(isDark: Boolean, isAmoled: Boolean): LiquidVisualPalette {
    val colorScheme = MaterialTheme.colorScheme
    return remember(colorScheme, isDark, isAmoled) {
        LiquidVisualPalette(
            isDark = isDark,
            isAmoled = isAmoled,
            cardSurface = liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.90f),
            actionSurface = liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.76f else 0.90f),
            modalSurface = liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.92f else 0.97f),
            displaySurface = liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.72f else 0.88f),
            cardBorder = liquidGlassBorderBrush(isDark)
        )
    }
}

@Composable
fun currentLiquidPalette(): LiquidVisualPalette {
    LocalLiquidPalette.current?.let { return it }
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black
    return rememberLiquidVisualPalette(isDark, isAmoled)
}

package com.mathflow.app.ui.theme

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.mathflow.app.data.AppSettings
import com.mathflow.app.engine.EngineStrings

enum class AccentPalette(
    val id: String,
    private val labelRu: String,
    private val labelEn: String,
    val swatchColor: Color
) {
    BLUE("BLUE", "Samsung Синий", "Samsung Blue", Color(0xFF315FAF)),
    VIOLET("VIOLET", "Фиолетовый", "Violet", Color(0xFF7B4DFF)),
    EMERALD("EMERALD", "Изумруд", "Emerald", Color(0xFF1E8E63)),
    ROSE("ROSE", "Розовый", "Rose", Color(0xFFD8436B)),
    GRAPHITE("GRAPHITE", "Графит", "Graphite", Color(0xFF566074));

    val label: String
        get() = EngineStrings.t(labelRu, labelEn)

    companion object {
        fun fromId(id: String): AccentPalette = entries.firstOrNull { it.id == id } ?: BLUE
    }
}

fun resolveColorScheme(
    themeMode: String,
    accentPalette: String,
    dynamicColor: Boolean,
    systemDark: Boolean,
    context: Context
): ColorScheme {
    val isDark = when (themeMode) {
        "LIGHT" -> false
        "DARK", "AMOLED" -> true
        else -> systemDark
    }
    val isAmoled = themeMode == "AMOLED"

    val baseScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        staticSchemeFor(AccentPalette.fromId(accentPalette), isDark)
    }

    return if (isAmoled) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color(0xFF14161D),
            surfaceVariant = Color(0xFF1E1E24),
            secondaryContainer = Color(0xFF1E1E24),
            onSecondaryContainer = Color(0xFFECEEF4),
            outline = Color(0xFF2D2D36)
        )
    } else {
        baseScheme
    }
}

private fun staticSchemeFor(palette: AccentPalette, isDark: Boolean): ColorScheme = when (palette) {
    AccentPalette.BLUE -> if (isDark) {
        darkColorScheme(
            primary = Color(0xFFA9C4FF),
            onPrimary = Color(0xFF0F2B5B),
            primaryContainer = Color(0xFF28467A),
            onPrimaryContainer = Color(0xFFDCE6FF),
            secondary = Color(0xFFB7C6E2),
            secondaryContainer = Color(0xFF232B3A),
            onSecondaryContainer = Color(0xFFE0E6F2),
            tertiary = Color(0xFFFFB4AB),
            background = Color(0xFF11141B),
            surface = Color(0xFF191E28),
            surfaceVariant = Color(0xFF252C39),
            onSurface = Color(0xFFE8ECF5),
            onSurfaceVariant = Color(0xFFB8C0D0),
            outline = Color(0xFF3B4557),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF7D2421),
            onErrorContainer = Color(0xFFFFDAD6)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF315FAF),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFDCE6FF),
            onPrimaryContainer = Color(0xFF102B5D),
            secondary = Color(0xFF52617A),
            secondaryContainer = Color(0xFFE6ECF6),
            onSecondaryContainer = Color(0xFF1A2438),
            tertiary = Color(0xFFB54434),
            background = Color(0xFFF4F6FA),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE9EDF5),
            onSurface = Color(0xFF171B24),
            onSurfaceVariant = Color(0xFF596273),
            outline = Color(0xFFD4D9E3),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002)
        )
    }
    AccentPalette.VIOLET -> if (isDark) {
        darkColorScheme(
            primary = Color(0xFFCDB9FF),
            onPrimary = Color(0xFF34186B),
            primaryContainer = Color(0xFF4D3189),
            onPrimaryContainer = Color(0xFFEBE2FF),
            secondary = Color(0xFFCBBEE6),
            secondaryContainer = Color(0xFF2A243B),
            onSecondaryContainer = Color(0xFFE9E2F6),
            tertiary = Color(0xFFFFB2C8),
            background = Color(0xFF12101A),
            surface = Color(0xFF1B1826),
            surfaceVariant = Color(0xFF272336),
            onSurface = Color(0xFFEEEAF6),
            onSurfaceVariant = Color(0xFFC4BBD4),
            outline = Color(0xFF3E3852),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF7D2421),
            onErrorContainer = Color(0xFFFFDAD6)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF6B46E5),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFECE4FF),
            onPrimaryContainer = Color(0xFF26105B),
            secondary = Color(0xFF62597C),
            secondaryContainer = Color(0xFFEDEAF6),
            onSecondaryContainer = Color(0xFF221C35),
            tertiary = Color(0xFFB54166),
            background = Color(0xFFF5F4FA),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFECEAF5),
            onSurface = Color(0xFF1A1724),
            onSurfaceVariant = Color(0xFF5D566F),
            outline = Color(0xFFD6D2E4),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002)
        )
    }
    AccentPalette.EMERALD -> if (isDark) {
        darkColorScheme(
            primary = Color(0xFF7ADBB0),
            onPrimary = Color(0xFF003824),
            primaryContainer = Color(0xFF0C5237),
            onPrimaryContainer = Color(0xFFBDFFDE),
            secondary = Color(0xFFB3CCC0),
            secondaryContainer = Color(0xFF1E2D26),
            onSecondaryContainer = Color(0xFFDCECE4),
            tertiary = Color(0xFF9AC9FF),
            background = Color(0xFF0F1613),
            surface = Color(0xFF17201C),
            surfaceVariant = Color(0xFF212E28),
            onSurface = Color(0xFFE6F0EB),
            onSurfaceVariant = Color(0xFFB3C5BC),
            outline = Color(0xFF374A41),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF7D2421),
            onErrorContainer = Color(0xFFFFDAD6)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF1A845B),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFCFF7E5),
            onPrimaryContainer = Color(0xFF053320),
            secondary = Color(0xFF4B6458),
            secondaryContainer = Color(0xFFE2EFE9),
            onSecondaryContainer = Color(0xFF142820),
            tertiary = Color(0xFF2B6CB0),
            background = Color(0xFFF2F7F4),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE5EFEA),
            onSurface = Color(0xFF141E19),
            onSurfaceVariant = Color(0xFF51635A),
            outline = Color(0xFFCDE0D6),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002)
        )
    }
    AccentPalette.ROSE -> if (isDark) {
        darkColorScheme(
            primary = Color(0xFFFFB2C4),
            onPrimary = Color(0xFF5F112A),
            primaryContainer = Color(0xFF812440),
            onPrimaryContainer = Color(0xFFFFD9E1),
            secondary = Color(0xFFE2BDC6),
            secondaryContainer = Color(0xFF34242A),
            onSecondaryContainer = Color(0xFFF3E2E6),
            tertiary = Color(0xFFA9C4FF),
            background = Color(0xFF181114),
            surface = Color(0xFF23191D),
            surfaceVariant = Color(0xFF32242A),
            onSurface = Color(0xFFF4E9EC),
            onSurfaceVariant = Color(0xFFD1BCC2),
            outline = Color(0xFF4B373F),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF7D2421),
            onErrorContainer = Color(0xFFFFDAD6)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFFCA3B63),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFFFE0E8),
            onPrimaryContainer = Color(0xFF4D0920),
            secondary = Color(0xFF74565E),
            secondaryContainer = Color(0xFFF4E6EA),
            onSecondaryContainer = Color(0xFF2E1A20),
            tertiary = Color(0xFF315FAF),
            background = Color(0xFFFAF3F5),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFF3E6EA),
            onSurface = Color(0xFF23171B),
            onSurfaceVariant = Color(0xFF6B585E),
            outline = Color(0xFFE2CFD5),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002)
        )
    }
    AccentPalette.GRAPHITE -> if (isDark) {
        darkColorScheme(
            primary = Color(0xFFBDC6D8),
            onPrimary = Color(0xFF242C3A),
            primaryContainer = Color(0xFF3A4456),
            onPrimaryContainer = Color(0xFFE5EAF4),
            secondary = Color(0xFFBFC5CF),
            secondaryContainer = Color(0xFF252931),
            onSecondaryContainer = Color(0xFFE4E7EE),
            tertiary = Color(0xFF8CD3FF),
            background = Color(0xFF121316),
            surface = Color(0xFF1B1D22),
            surfaceVariant = Color(0xFF262A31),
            onSurface = Color(0xFFEAEDF2),
            onSurfaceVariant = Color(0xFFB8BEC9),
            outline = Color(0xFF3F4550),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF7D2421),
            onErrorContainer = Color(0xFFFFDAD6)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF475266),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE0E5EE),
            onPrimaryContainer = Color(0xFF19202B),
            secondary = Color(0xFF59606D),
            secondaryContainer = Color(0xFFE8EBF0),
            onSecondaryContainer = Color(0xFF1D222B),
            tertiary = Color(0xFF2C6FB8),
            background = Color(0xFFF4F5F7),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE8EBEF),
            onSurface = Color(0xFF181B20),
            onSurfaceVariant = Color(0xFF5C626E),
            outline = Color(0xFFD2D6DE),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002)
        )
    }
}

@Composable
fun MathFlowTheme(
    settings: AppSettings,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val colors = resolveColorScheme(
        themeMode = settings.themeMode,
        accentPalette = settings.accentPalette,
        dynamicColor = settings.dynamicColor,
        systemDark = systemDark,
        context = context
    )

    val view = LocalView.current
    val useLightBars = when (settings.themeMode) {
        "LIGHT" -> true
        "DARK", "AMOLED" -> false
        else -> !systemDark
    }
    SideEffect {
        val activity = view.context as? Activity
        activity?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = useLightBars
            controller.isAppearanceLightNavigationBars = useLightBars
        }
    }

    MaterialTheme(
        colorScheme = colors,
        content = content
    )
}

fun resolveIsDarkTheme(themeMode: String, systemDark: Boolean): Boolean = when (themeMode) {
    "LIGHT" -> false
    "DARK", "AMOLED" -> true
    else -> systemDark
}

fun isAmoledTheme(themeMode: String): Boolean =
    themeMode.equals("AMOLED", ignoreCase = true)

fun mathFlowBackgroundBrush(themeMode: String, colorScheme: ColorScheme): Brush {
    if (isAmoledTheme(themeMode)) {
        return Brush.verticalGradient(
            colors = listOf(Color.Black, Color(0xFF04060A), Color.Black)
        )
    }
    return Brush.verticalGradient(
        colors = listOf(
            colorScheme.background,
            colorScheme.surfaceVariant.copy(alpha = 0.24f),
            colorScheme.background
        )
    )
}

fun liquidGlassSurfaceColor(
    colorScheme: ColorScheme,
    isDark: Boolean,
    isAmoled: Boolean,
    alpha: Float = if (isDark) 0.72f else 0.84f
): Color {
    val overlay = when {
        isAmoled -> Color(0xFF14161D).copy(alpha = alpha.coerceAtLeast(0.84f))
        isDark -> colorScheme.surfaceVariant.copy(alpha = alpha)
        else -> colorScheme.surface.copy(alpha = alpha.coerceAtLeast(0.84f))
    }
    return overlay.compositeOver(colorScheme.background)
}

fun liquidGlassBorderBrush(isDark: Boolean): Brush = Brush.linearGradient(
    colors = if (isDark) {
        listOf(
            Color.White.copy(alpha = 0.22f),
            Color.White.copy(alpha = 0.08f),
            Color.White.copy(alpha = 0.04f)
        )
    } else {
        listOf(
            Color.White.copy(alpha = 0.85f),
            Color.Black.copy(alpha = 0.06f),
            Color.Black.copy(alpha = 0.09f)
        )
    }
)

/**
 * Draws smooth alpha/color fade-outs at horizontal edges only when the scroll container can scroll
 * in that direction. When [fadeColor] is supplied, draws cached edge gradient scrims directly with
 * zero offscreen layer (`saveLayer`) overhead. Reads scroll offsets purely inside Draw phase (0 recompositions).
 */
fun Modifier.horizontalFadingEdge(
    scrollState: ScrollState,
    fadeWidth: Dp = 20.dp,
    fadeColor: Color? = null
): Modifier = if (fadeColor != null) {
    drawWithCache {
        val fadePx = fadeWidth.toPx().coerceAtMost(size.width * 0.28f)
        val valid = size.width > 1f && fadePx > 0f
        val leftBrush = if (valid) {
            Brush.horizontalGradient(
                colors = listOf(fadeColor, fadeColor.copy(alpha = 0f)),
                startX = 0f,
                endX = fadePx
            )
        } else null
        val rightStartX = size.width - fadePx
        val rightBrush = if (valid) {
            Brush.horizontalGradient(
                colors = listOf(fadeColor.copy(alpha = 0f), fadeColor),
                startX = rightStartX,
                endX = size.width
            )
        } else null
        onDrawWithContent {
            drawContent()
            val maxScroll = scrollState.maxValue
            if (maxScroll <= 0 || !valid) return@onDrawWithContent
            if (scrollState.value > 2 && leftBrush != null) {
                drawRect(
                    brush = leftBrush,
                    topLeft = Offset.Zero,
                    size = Size(fadePx, size.height)
                )
            }
            if (scrollState.value < maxScroll - 2 && rightBrush != null) {
                drawRect(
                    brush = rightBrush,
                    topLeft = Offset(rightStartX, 0f),
                    size = Size(fadePx, size.height)
                )
            }
        }
    }
} else {
    graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    }.drawWithContent {
        drawContent()
        val maxScroll = scrollState.maxValue
        if (maxScroll <= 0 || size.width <= 1f) return@drawWithContent
        val fadePx = fadeWidth.toPx().coerceAtMost(size.width * 0.28f)
        if (scrollState.value > 2) {
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black,
                    startX = 0f,
                    endX = fadePx
                ),
                topLeft = Offset.Zero,
                size = Size(fadePx, size.height),
                blendMode = BlendMode.DstIn
            )
        }
        if (scrollState.value < maxScroll - 2) {
            val startX = size.width - fadePx
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Black,
                    1f to Color.Transparent,
                    startX = startX,
                    endX = size.width
                ),
                topLeft = Offset(startX, 0f),
                size = Size(fadePx, size.height),
                blendMode = BlendMode.DstIn
            )
        }
    }
}

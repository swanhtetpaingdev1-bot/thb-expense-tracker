package com.expensetracker.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.expensetracker.app.data.local.preferences.TextSizeScale
import com.expensetracker.app.data.local.preferences.ThemePalette

private fun lightScheme(primary: Long, container: Long, onContainer: Long): ColorScheme = lightColorScheme(
    primary = Color(primary),
    onPrimary = Color.White,
    primaryContainer = Color(container),
    onPrimaryContainer = Color(onContainer),
    secondary = Color(0xFF475569),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF1E293B),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
)

private fun darkScheme(primary: Long, onPrimary: Long, container: Long, onContainer: Long): ColorScheme = darkColorScheme(
    primary = Color(primary),
    onPrimary = Color(onPrimary),
    primaryContainer = Color(container),
    onPrimaryContainer = Color(onContainer),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF334155),
    onSecondaryContainer = Color(0xFFE2E8F0),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
)

fun paletteColorScheme(palette: ThemePalette, darkTheme: Boolean): ColorScheme = when (palette) {
    ThemePalette.EMERALD -> if (darkTheme) {
        darkScheme(0xFF2DD4BF, 0xFF042F2E, 0xFF115E59, 0xFFCCFBF1)
    } else {
        lightScheme(0xFF0F766E, 0xFFCCFBF1, 0xFF115E59)
    }
    ThemePalette.OCEAN -> if (darkTheme) {
        darkScheme(0xFF818CF8, 0xFF1E1B4B, 0xFF312E81, 0xFFE0E7FF)
    } else {
        lightScheme(0xFF3730A3, 0xFFE0E7FF, 0xFF1E1B4B)
    }
    ThemePalette.SUNSET -> if (darkTheme) {
        darkScheme(0xFFFB923C, 0xFF431407, 0xFF7C2D12, 0xFFFFEDD5)
    } else {
        lightScheme(0xFFC2410C, 0xFFFFEDD5, 0xFF7C2D12)
    }
    ThemePalette.PLUM -> if (darkTheme) {
        darkScheme(0xFFC084FC, 0xFF3B0764, 0xFF581C87, 0xFFF3E8FF)
    } else {
        lightScheme(0xFF7E22CE, 0xFFF3E8FF, 0xFF581C87)
    }
}

@Composable
fun ExpenseTrackerTheme(
    palette: ThemePalette = ThemePalette.EMERALD,
    useDynamicColor: Boolean = false,
    textSizeScale: TextSizeScale = TextSizeScale.MEDIUM,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colors = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        paletteColorScheme(palette, darkTheme)
    }

    val currentDensity = LocalDensity.current
    val scaledDensity = Density(
        density = currentDensity.density,
        fontScale = currentDensity.fontScale * textSizeScale.fontScale,
    )

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        MaterialTheme(
            colorScheme = colors,
            typography = ExpenseTypography,
            content = content,
        )
    }
}

package com.expensetracker.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.expensetracker.app.data.local.preferences.TextSizeScale
import com.expensetracker.app.data.local.preferences.ThemePalette
import com.expensetracker.app.data.local.preferences.UserPreferences
import com.expensetracker.app.domain.theme.ResolvedAppTheme
import com.expensetracker.app.domain.theme.ThemeScheduleResolver
import kotlinx.coroutines.delay
import java.time.LocalTime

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
    outlineVariant = Color(0xFFE2E8F0),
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
    outlineVariant = Color(0xFF1E293B),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
)

private fun amoledScheme(primary: Long, onPrimary: Long, container: Long, onContainer: Long): ColorScheme = darkColorScheme(
    primary = Color(primary),
    onPrimary = Color(onPrimary),
    primaryContainer = Color(container),
    onPrimaryContainer = Color(onContainer),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF1E2430),
    onSecondaryContainer = Color(0xFFE2E8F0),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1A1F29),
    onSurfaceVariant = Color(0xFF9CA3AF),
    outline = Color(0xFF262C3A),
    outlineVariant = Color(0xFF1A1F29),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF5C1515),
    onErrorContainer = Color(0xFFFEE2E2),
)

fun paletteColorScheme(
    palette: ThemePalette,
    darkTheme: Boolean,
    amoledDark: Boolean = false,
): ColorScheme {
    fun darkOrAmoled(primary: Long, onPrimary: Long, container: Long, onContainer: Long): ColorScheme =
        if (amoledDark) amoledScheme(primary, onPrimary, container, onContainer)
        else darkScheme(primary, onPrimary, container, onContainer)

    return when (palette) {
        ThemePalette.EMERALD -> if (darkTheme) {
            darkOrAmoled(0xFF2DD4BF, 0xFF042F2E, 0xFF115E59, 0xFFCCFBF1)
        } else {
            lightScheme(0xFF0F766E, 0xFFCCFBF1, 0xFF115E59)
        }
        ThemePalette.OCEAN -> if (darkTheme) {
            darkOrAmoled(0xFF818CF8, 0xFF1E1B4B, 0xFF312E81, 0xFFE0E7FF)
        } else {
            lightScheme(0xFF3730A3, 0xFFE0E7FF, 0xFF1E1B4B)
        }
        ThemePalette.SUNSET -> if (darkTheme) {
            darkOrAmoled(0xFFFB923C, 0xFF431407, 0xFF7C2D12, 0xFFFFEDD5)
        } else {
            lightScheme(0xFFC2410C, 0xFFFFEDD5, 0xFF7C2D12)
        }
        ThemePalette.PLUM -> if (darkTheme) {
            darkOrAmoled(0xFFC084FC, 0xFF3B0764, 0xFF581C87, 0xFFF3E8FF)
        } else {
            lightScheme(0xFF7E22CE, 0xFFF3E8FF, 0xFF581C87)
        }
    }
}

object ExpenseTrackerTheme {
    val semanticColors: AppSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAppSemanticColors.current
}

/**
 * Resolves the active dark/AMOLED theme state from [prefs], system dark mode,
 * and the optional scheduled Night Mode window — re-evaluating on `ON_RESUME`
 * and minute boundaries while the app is foregrounded (zero background alarms).
 */
@Composable
fun rememberResolvedAppTheme(prefs: UserPreferences): ResolvedAppTheme {
    val systemIsDark = isSystemInDarkTheme()
    val lifecycleOwner = LocalLifecycleOwner.current
    var currentTime by remember { mutableStateOf(LocalTime.now()) }

    DisposableEffect(lifecycleOwner, prefs.nightScheduleEnabled) {
        if (!prefs.nightScheduleEnabled) {
            return@DisposableEffect onDispose {}
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                currentTime = LocalTime.now()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(prefs.nightScheduleEnabled) {
        if (!prefs.nightScheduleEnabled) return@LaunchedEffect
        while (true) {
            val now = LocalTime.now()
            currentTime = now
            val millisUntilNextMinute = ((60 - now.second) * 1000L - (now.nano / 1_000_000L)).coerceAtLeast(1_000L) + 50L
            delay(millisUntilNextMinute)
        }
    }

    return remember(
        prefs.themeMode,
        systemIsDark,
        prefs.amoledDarkEnabled,
        prefs.nightScheduleEnabled,
        prefs.nightStartMinuteOfDay,
        prefs.nightEndMinuteOfDay,
        currentTime.hour,
        currentTime.minute,
    ) {
        ThemeScheduleResolver.resolve(
            themeMode = prefs.themeMode,
            systemIsDark = systemIsDark,
            amoledDarkEnabled = prefs.amoledDarkEnabled,
            nightScheduleEnabled = prefs.nightScheduleEnabled,
            nightStartMinuteOfDay = prefs.nightStartMinuteOfDay,
            nightEndMinuteOfDay = prefs.nightEndMinuteOfDay,
            now = currentTime,
        )
    }
}

@Composable
fun ExpenseTrackerTheme(
    palette: ThemePalette = ThemePalette.EMERALD,
    useDynamicColor: Boolean = false,
    textSizeScale: TextSizeScale = TextSizeScale.MEDIUM,
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoledDark: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val effectiveAmoled = darkTheme && amoledDark
    val colors = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) {
            val base = dynamicDarkColorScheme(context)
            if (effectiveAmoled) {
                base.copy(
                    background = Color(0xFF000000),
                    surface = Color(0xFF111318),
                    surfaceVariant = Color(0xFF1A1F29),
                    outline = Color(0xFF262C3A),
                    outlineVariant = Color(0xFF1A1F29),
                )
            } else {
                base
            }
        } else {
            dynamicLightColorScheme(context)
        }
    } else {
        paletteColorScheme(palette, darkTheme, effectiveAmoled)
    }

    val semanticColors = when {
        !darkTheme -> LightAppSemanticColors
        effectiveAmoled -> AmoledAppSemanticColors
        else -> DarkAppSemanticColors
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val currentDensity = LocalDensity.current
    val scaledDensity = Density(
        density = currentDensity.density,
        fontScale = currentDensity.fontScale * textSizeScale.fontScale,
    )

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalAppSemanticColors provides semanticColors,
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = ExpenseTypography,
            content = content,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

package com.pace.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Immutable
data class PaceExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val information: Color,
    val informationContainer: Color,
    val route: Color,
    val compare: Color,
    val routeSecondary: Color,
    val routeTertiary: Color,
    val routeQuaternary: Color,
)

private val LightExtendedColors = PaceExtendedColors(
    success = Success, onSuccess = SurfaceWhite, successContainer = SuccessContainer,
    warning = Warning, onWarning = Ink, warningContainer = WarningContainer,
    error = Error, onError = SurfaceWhite, errorContainer = ErrorContainer,
    information = Information, informationContainer = InformationContainer,
    route = RouteOrange, compare = CompareViolet, routeSecondary = RouteBlue,
    routeTertiary = RouteGreen, routeQuaternary = RouteRed,
)

private val DarkExtendedColors = PaceExtendedColors(
    success = DarkSuccess, onSuccess = DarkField, successContainer = DarkSuccessContainer,
    warning = DarkWarning, onWarning = DarkField, warningContainer = DarkWarningContainer,
    error = DarkError, onError = DarkField, errorContainer = DarkErrorContainer,
    information = DarkInformation, informationContainer = DarkInformationContainer,
    route = DarkRouteOrange, compare = DarkCompareViolet, routeSecondary = DarkRouteBlue,
    routeTertiary = DarkRouteGreen, routeQuaternary = DarkRouteRed,
)

private val LocalPaceColors = staticCompositionLocalOf { LightExtendedColors }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalPaceDarkTheme = staticCompositionLocalOf { false }

val MaterialTheme.paceColors: PaceExtendedColors
    @Composable get() = LocalPaceColors.current

private val LightScheme = lightColorScheme(
    primary = PaceOrange,
    onPrimary = SurfaceWhite,
    primaryContainer = PaceOrangeContainerLight,
    onPrimaryContainer = PaceOrangeOnContainerLight,
    secondary = Color(0xFF1E293B),
    onSecondary = SurfaceWhite,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF0F172A),
    tertiary = River,
    onTertiary = SurfaceWhite,
    tertiaryContainer = Color(0xFFE0F2FE),
    onTertiaryContainer = Color(0xFF0C4A6E),
    background = FieldPaper,
    onBackground = Ink,
    surface = SurfaceWhite,
    onSurface = Ink,
    surfaceVariant = Color(0xFFECEFF4),
    onSurfaceVariant = QuietText,
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFFCBD5E1),
    surfaceContainerLowest = SurfaceWhite,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE8EDF3),
    surfaceContainerHighest = Color(0xFFDCE3EC),
    error = Error,
    onError = SurfaceWhite,
    errorContainer = ErrorContainer,
    onErrorContainer = Color(0xFF7F1D1D),
)

private val DarkScheme = darkColorScheme(
    primary = PaceOrangeDark,
    onPrimary = Color(0xFF280900),
    primaryContainer = PaceOrangeContainerDark,
    onPrimaryContainer = PaceOrangeOnContainerDark,
    secondary = Color(0xFFCBD5E1),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF26303E),
    onSecondaryContainer = DarkInk,
    tertiary = DarkRiver,
    onTertiary = Color(0xFF082F49),
    tertiaryContainer = Color(0xFF0C4A6E),
    onTertiaryContainer = Color(0xFFE0F2FE),
    background = DarkField,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceHigh,
    onSurfaceVariant = DarkQuiet,
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFF334155),
    surfaceContainerLowest = Color(0xFF090B0E),
    surfaceContainerLow = DarkSurfaceLow,
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkSurfaceHighest,
    error = DarkError,
    onError = Color(0xFF450A0A),
    errorContainer = DarkErrorContainer,
    onErrorContainer = Color(0xFFFEE2E2),
)

private val LightHighContrastScheme = LightScheme.copy(
    primary = Color(0xFFD13A00),
    onPrimary = Color.White,
    secondary = Color(0xFF0F172A),
    onSurface = Color(0xFF090D12),
    onSurfaceVariant = Color(0xFF334155),
    outline = Color(0xFF475569),
    outlineVariant = Color(0xFF94A3B8),
)

private val DarkHighContrastScheme = DarkScheme.copy(
    primary = Color(0xFFFF8C5A),
    onPrimary = Color(0xFF1F0600),
    secondary = Color(0xFFF8FAFC),
    onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFF64748B),
)

@Composable
fun PaceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    highContrast: Boolean = false,
    reducedMotion: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme && highContrast -> DarkHighContrastScheme
        darkTheme -> DarkScheme
        highContrast -> LightHighContrastScheme
        else -> LightScheme
    }
    CompositionLocalProvider(
        LocalPaceColors provides if (darkTheme) DarkExtendedColors else LightExtendedColors,
        LocalReducedMotion provides reducedMotion,
        LocalPaceDarkTheme provides darkTheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PaceTypography,
            shapes = PaceShapes,
            content = content,
        )
    }
}

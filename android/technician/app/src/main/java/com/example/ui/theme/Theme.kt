package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class FleetOpsSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val critical: Color,
    val criticalContainer: Color,
    val onCriticalContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val assigned: Color,
    val assignedContainer: Color,
    val onAssignedContainer: Color,
    val cardBorder: Color,
    val subtleText: Color,
    val heroStart: Color,
    val heroEnd: Color,
)

private val LightSemanticColors = FleetOpsSemanticColors(
    success = Emerald600,
    onSuccess = PureWhite,
    successContainer = Emerald50,
    onSuccessContainer = Emerald700,
    warning = Amber600,
    warningContainer = Amber50,
    onWarningContainer = Amber700,
    critical = Red600,
    criticalContainer = Red50,
    onCriticalContainer = Red700,
    info = Blue600,
    infoContainer = Blue50,
    onInfoContainer = Blue700,
    assigned = Purple600,
    assignedContainer = Purple50,
    onAssignedContainer = Purple700,
    cardBorder = Slate200,
    subtleText = Slate600,
    heroStart = Navy900,
    heroEnd = Navy700,
)

private val DarkSemanticColors = FleetOpsSemanticColors(
    success = Emerald500,
    onSuccess = Navy950,
    successContainer = Color(0xFF064E3B),
    onSuccessContainer = Emerald100,
    warning = Amber500,
    warningContainer = Color(0xFF78350F),
    onWarningContainer = Amber100,
    critical = Red500,
    criticalContainer = Color(0xFF7F1D1D),
    onCriticalContainer = Red100,
    info = Color(0xFF60A5FA),
    infoContainer = Color(0xFF1E3A8A),
    onInfoContainer = Blue100,
    assigned = Color(0xFFA78BFA),
    assignedContainer = Color(0xFF4C1D95),
    onAssignedContainer = Purple100,
    cardBorder = Color(0xFF23395B),
    subtleText = Slate400,
    heroStart = Navy950,
    heroEnd = Navy800,
)

val LocalFleetOpsColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColorScheme = lightColorScheme(
    primary = Navy900,
    onPrimary = PureWhite,
    primaryContainer = Navy100,
    onPrimaryContainer = Navy950,
    secondary = Emerald600,
    onSecondary = PureWhite,
    secondaryContainer = Emerald100,
    onSecondaryContainer = Emerald700,
    tertiary = Blue600,
    onTertiary = PureWhite,
    tertiaryContainer = Blue50,
    onTertiaryContainer = Blue700,
    background = Slate50,
    onBackground = Slate900,
    surface = PureWhite,
    onSurface = Slate900,
    surfaceVariant = Slate100,
    onSurfaceVariant = Slate600,
    outline = Slate300,
    outlineVariant = Slate200,
    error = Red600,
    onError = PureWhite,
    errorContainer = Red50,
    onErrorContainer = Red700,
)

private val DarkColorScheme = darkColorScheme(
    primary = Emerald500,
    onPrimary = Navy950,
    primaryContainer = Navy800,
    onPrimaryContainer = PureWhite,
    secondary = Color(0xFF60A5FA),
    onSecondary = Navy950,
    secondaryContainer = Color(0xFF1E3A8A),
    onSecondaryContainer = Blue100,
    tertiary = Amber500,
    onTertiary = Navy950,
    background = Navy950,
    onBackground = Slate100,
    surface = Navy900,
    onSurface = Slate100,
    surfaceVariant = Navy800,
    onSurfaceVariant = Slate400,
    outline = Color(0xFF334E76),
    outlineVariant = Color(0xFF23395B),
    error = Red500,
    onError = Navy950,
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Red100,
)

val FleetOpsShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

object FleetOpsThemeTokens {
    val colors: FleetOpsSemanticColors
        @Composable get() = LocalFleetOpsColors.current
}

@Composable
fun FleetOpsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalFleetOpsColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FleetOpsTypography,
            shapes = FleetOpsShapes,
            content = content,
        )
    }
}

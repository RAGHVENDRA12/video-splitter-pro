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
data class ExtendedColors(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val proBadgeBackground: Color,
    val proBadgeContent: Color,
    val cardElevated: Color
)

val LocalExtendedColors = staticCompositionLocalOf {
    ExtendedColors(
        success = EmeraldSuccess,
        successContainer = EmeraldContainer,
        warning = AmberWarning,
        warningContainer = AmberContainer,
        proBadgeBackground = SunsetCoralContainer,
        proBadgeContent = DeepRubyText,
        cardElevated = PureWhiteSurface
    )
}

private val LightColorScheme = lightColorScheme(
    primary = CoralRedPrimary,
    onPrimary = Color.White,
    primaryContainer = SunsetCoralContainer,
    onPrimaryContainer = DeepRubyText,
    secondary = PromoCrimsonTop,
    onSecondary = Color.White,
    secondaryContainer = PaleBlushContainer,
    onSecondaryContainer = DeepRubyText,
    tertiary = CoralRedDark,
    onTertiary = Color.White,
    background = IvoryBlushBackground,
    onBackground = EspressoCharcoal,
    surface = IvoryBlushBackground,
    onSurface = EspressoCharcoal,
    surfaceVariant = RosePetalSurface,
    onSurfaceVariant = MutedPlumGray,
    surfaceContainerLowest = PureWhiteSurface,
    surfaceContainerLow = RosePetalSurface,
    surfaceContainer = PaleBlushContainer,
    outline = SoftRoseOutline,
    outlineVariant = PaleBlushContainer,
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonErrorContainer,
    onErrorContainer = CrimsonError
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkCoralPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = Color(0xFF6B1420),
    onPrimaryContainer = Color(0xFFFFDADB),
    secondary = Color(0xFFFF8A90),
    onSecondary = DarkOnPrimary,
    secondaryContainer = DarkBlushContainer,
    onSecondaryContainer = Color(0xFFFFDADB),
    background = DarkVelvetBackground,
    onBackground = DarkInkPrimary,
    surface = DarkVelvetBackground,
    onSurface = DarkInkPrimary,
    surfaceVariant = DarkRoseSurface,
    onSurfaceVariant = DarkInkSecondary,
    surfaceContainerLowest = Color(0xFF1F1416),
    surfaceContainerLow = DarkRoseSurface,
    surfaceContainer = DarkBlushContainer,
    outline = DarkRoseOutline,
    outlineVariant = DarkBlushContainer,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val VideoSplitterShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VideoSplitterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) {
        ExtendedColors(
            success = Color(0xFF5DD8A0),
            successContainer = Color(0xFF153D2B),
            warning = Color(0xFFFFC166),
            warningContainer = Color(0xFF452E0D),
            proBadgeBackground = Color(0xFF5F1A24),
            proBadgeContent = Color(0xFFFFC4C8),
            cardElevated = Color(0xFF2B1D1F)
        )
    } else {
        ExtendedColors(
            success = EmeraldSuccess,
            successContainer = EmeraldContainer,
            warning = AmberWarning,
            warningContainer = AmberContainer,
            proBadgeBackground = SunsetCoralContainer,
            proBadgeContent = DeepRubyText,
            cardElevated = PureWhiteSurface
        )
    }

    CompositionLocalProvider(LocalExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VideoSplitterTypography,
            shapes = VideoSplitterShapes,
            content = content
        )
    }
}

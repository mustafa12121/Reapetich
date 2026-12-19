package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = RepeateckBlue,
    onPrimary = PureWhite,
    primaryContainer = RepeateckBlueContainerLight,
    onPrimaryContainer = RepeateckOnBlueContainerLight,
    secondary = RepeateckCyan,
    onSecondary = PureWhite,
    secondaryContainer = RepeateckCyanContainerLight,
    onSecondaryContainer = RepeateckOnCyanContainerLight,
    tertiary = RepeateckAmber,
    onTertiary = PureWhite,
    tertiaryContainer = RepeateckAmberContainerLight,
    onTertiaryContainer = RepeateckOnAmberContainerLight,
    background = SoftWhiteBg,
    onBackground = TextPrimaryLight,
    surface = PureWhiteSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = SoftBlueSurfaceLow,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = PureWhiteSurface,
    surfaceContainerLow = SoftBlueSurfaceLow,
    surfaceContainer = SoftBlueSurface,
    surfaceContainerHigh = SoftBlueSurfaceHigh,
    outline = SlateBorderLight,
    scrim = PlayerScrim,
    error = ErrorRedLight,
    onError = PureWhite,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = RepeateckSky,
    onPrimary = RepeateckOnBlueDark,
    primaryContainer = RepeateckBlueContainerDark,
    onPrimaryContainer = RepeateckOnBlueContainerDark,
    secondary = RepeateckCyanBright,
    onSecondary = RepeateckOnCyanDark,
    secondaryContainer = RepeateckCyanContainerDark,
    onSecondaryContainer = RepeateckOnCyanContainerDark,
    tertiary = RepeateckAmberBright,
    onTertiary = RepeateckOnAmberDark,
    tertiaryContainer = RepeateckAmberContainerDark,
    onTertiaryContainer = RepeateckOnAmberContainerDark,
    background = DeepNavyBg,
    onBackground = TextPrimaryDark,
    surface = NavySurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = NavySurfaceHigh,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = DeepNavyBg,
    surfaceContainerLow = NavySurface,
    surfaceContainer = NavySurfaceHigh,
    surfaceContainerHigh = NavySurfaceHighest,
    outline = SlateBorderDark,
    scrim = PlayerScrim,
    error = ErrorRedDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

val RepeateckShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun RepeateckTheme(
    darkTheme: Boolean = false,
    isArabic: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = repeateckTypography(isArabic = isArabic),
        shapes = RepeateckShapes,
        content = content
    )
}

package dk.expensesharing.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColorScheme = lightColorScheme(
    primary = VibrantEmerald,
    onPrimary = PureWhite,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = EmeraldOnContainerLight,
    secondary = VibrantEmerald,
    onSecondary = PureWhite,
    secondaryContainer = EmeraldContainerLight,
    onSecondaryContainer = EmeraldOnContainerLight,
    tertiary = VibrantEmerald,
    onTertiary = PureWhite,
    tertiaryContainer = EmeraldContainerLight,
    onTertiaryContainer = EmeraldOnContainerLight,
    error = CoralRed,
    onError = PureWhite,
    errorContainer = CoralContainerLight,
    onErrorContainer = CoralOnContainerLight,
    background = OffWhite,
    onBackground = MidnightBlack,
    surface = PureWhite,
    onSurface = MidnightBlack,
    surfaceVariant = SlateSubtle,
    onSurfaceVariant = SlateMuted,
    surfaceTint = VibrantEmerald,
    surfaceBright = PureWhite,
    surfaceDim = SlateDivider,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = PureWhite,
    surfaceContainer = PureWhite,
    surfaceContainerHigh = SlateSubtle,
    surfaceContainerHighest = SlateSubtle,
    inverseSurface = MidnightBlack,
    inverseOnSurface = CloudWhite,
    inversePrimary = VibrantEmerald,
    outline = SlateOutline,
    outlineVariant = SlateDivider,
    scrim = MidnightBlack,
)

private val DarkColorScheme = darkColorScheme(
    primary = VibrantEmerald,
    onPrimary = PureWhite,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = EmeraldOnContainerDark,
    secondary = VibrantEmerald,
    onSecondary = PureWhite,
    secondaryContainer = EmeraldContainerDark,
    onSecondaryContainer = EmeraldOnContainerDark,
    tertiary = VibrantEmerald,
    onTertiary = PureWhite,
    tertiaryContainer = EmeraldContainerDark,
    onTertiaryContainer = EmeraldOnContainerDark,
    error = CoralRed,
    onError = PureWhite,
    errorContainer = CoralContainerDark,
    onErrorContainer = CoralOnContainerDark,
    background = InkBlue,
    onBackground = CloudWhite,
    surface = SlateIndigo,
    onSurface = CloudWhite,
    surfaceVariant = IndigoSubtle,
    onSurfaceVariant = IndigoMuted,
    surfaceTint = VibrantEmerald,
    surfaceBright = SlateIndigo,
    surfaceDim = InkBlue,
    surfaceContainerLowest = InkBlue,
    surfaceContainerLow = IndigoSubtle,
    surfaceContainer = SlateIndigo,
    surfaceContainerHigh = SlateIndigo,
    surfaceContainerHighest = SlateIndigo,
    inverseSurface = CloudWhite,
    inverseOnSurface = MidnightBlack,
    inversePrimary = VibrantEmerald,
    outline = IndigoOutline,
    outlineVariant = IndigoDivider,
    scrim = InkBlue,
)

@Composable
fun ExpenseSharingTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        content = content
    )
}

package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

private val MannyWinterDarkScheme = darkColorScheme(
    primary = ChampagneGoldPrimary,
    onPrimary = GoldInkDark,
    primaryContainer = WarmGoldContainerDark,
    onPrimaryContainer = WarmGoldTextDark,
    secondary = IceFrostSecondary,
    onSecondary = IceInkDark,
    secondaryContainer = IceContainerDark,
    onSecondaryContainer = IceTextDark,
    tertiary = HollyBerryTertiary,
    background = WinterNightBg,
    onBackground = SnowWhiteInk,
    surface = FrostedPineSurface,
    onSurface = SnowWhiteInk,
    surfaceVariant = DeepFrostVariant,
    onSurfaceVariant = FrostedSilverText,
    outline = IceHairlineDark,
    outlineVariant = IceHairlineVariantDark,
    error = WinterErrorDark,
    errorContainer = WinterErrorContainerDark,
    onErrorContainer = WinterOnErrorContainerDark
)

private val MannyWinterLightScheme = lightColorScheme(
    primary = EvergreenPinePrimary,
    onPrimary = Color.White,
    primaryContainer = PineContainerLight,
    onPrimaryContainer = PineOnContainerLight,
    secondary = WarmGoldSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = GoldContainerLight,
    onSecondaryContainer = GoldOnContainerLight,
    tertiary = HollyBerryLight,
    background = FreshSnowBg,
    onBackground = WinterInkLight,
    surface = PureFrostCard,
    onSurface = WinterInkLight,
    surfaceVariant = IceMistVariant,
    onSurfaceVariant = WinterSlateMutedLight,
    outline = IceHairlineLight,
    outlineVariant = IceHairlineVariantLight,
    error = WinterErrorLight,
    errorContainer = WinterErrorContainerLight,
    onErrorContainer = WinterOnErrorContainerLight
)

object MannyGradients {
    @Composable
    fun winterAccent(): Brush = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.secondary
        )
    )

    fun userBubbleColor(isDark: Boolean): Color =
        if (isDark) DeepFrostVariant else IceMistVariant
}

@Composable
fun MannyGptTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MannyWinterDarkScheme else MannyWinterLightScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MannyTypography,
        content = content
    )
}

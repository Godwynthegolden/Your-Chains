package com.example.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.preferences.AppThemeMode

private val CadenceLightColorScheme = lightColorScheme(
    primary = BotanicalForest,
    onPrimary = Color(0xFFFAF9F5),
    primaryContainer = MistSage,
    onPrimaryContainer = DeepForestInk,
    secondary = StoneMossSecondary,
    onSecondary = Color.White,
    secondaryContainer = SoftStoneSage,
    onSecondaryContainer = WarmCharcoalInk,
    tertiary = MutedAmberOchre,
    onTertiary = Color.White,
    tertiaryContainer = WarmSandTint,
    onTertiaryContainer = DeepOchreInk,
    error = EarthTerracotta,
    onError = Color.White,
    errorContainer = PaleClayTint,
    onErrorContainer = DeepTerracottaInk,
    background = LimestoneCanvas,
    onBackground = WarmCharcoalInk,
    surface = ChalkPorcelain,
    onSurface = WarmCharcoalInk,
    surfaceVariant = HonedTravertine,
    onSurfaceVariant = SlateTaupeInk,
    outline = ArchitecturalHairline,
    outlineVariant = Color(0xFFD2CEC3)
)

private val CadenceDarkColorScheme = darkColorScheme(
    primary = LuminousSage,
    onPrimary = Color(0xFF0E251A),
    primaryContainer = DeepPineContainer,
    onPrimaryContainer = PaleSageInk,
    secondary = Color(0xFFA2B3A9),
    onSecondary = Color(0xFF15241C),
    secondaryContainer = BasaltWell,
    onSecondaryContainer = ObsidianBoneInk,
    tertiary = WarmObsidianAmber,
    onTertiary = Color(0xFF2D1B06),
    tertiaryContainer = WarmObsidianAmberContainer,
    onTertiaryContainer = Color(0xFFFFDFB5),
    error = WarmObsidianTerracotta,
    onError = Color(0xFF390E08),
    errorContainer = WarmObsidianTerracottaContainer,
    onErrorContainer = Color(0xFFFFD4CE),
    background = ObsidianCanvas,
    onBackground = ObsidianBoneInk,
    surface = SmokedBasalt,
    onSurface = ObsidianBoneInk,
    surfaceVariant = BasaltWell,
    onSurfaceVariant = ObsidianMossInk,
    outline = BasaltHairline,
    outlineVariant = Color(0xFF212622)
)

private val CadenceShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

private val ThemeTransitionSpec = tween<Color>(
    durationMillis = 280,
    easing = FastOutSlowInEasing
)

@Composable
private fun animatedColor(target: Color, label: String): Color {
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = ThemeTransitionSpec,
        label = label
    )
    return color
}

@Composable
private fun animateCadenceColorScheme(target: ColorScheme): ColorScheme {
    return target.copy(
        primary = animatedColor(target.primary, "primary"),
        onPrimary = animatedColor(target.onPrimary, "onPrimary"),
        primaryContainer = animatedColor(target.primaryContainer, "primaryContainer"),
        onPrimaryContainer = animatedColor(target.onPrimaryContainer, "onPrimaryContainer"),
        background = animatedColor(target.background, "background"),
        onBackground = animatedColor(target.onBackground, "onBackground"),
        surface = animatedColor(target.surface, "surface"),
        onSurface = animatedColor(target.onSurface, "onSurface"),
        surfaceVariant = animatedColor(target.surfaceVariant, "surfaceVariant"),
        onSurfaceVariant = animatedColor(target.onSurfaceVariant, "onSurfaceVariant"),
        outline = animatedColor(target.outline, "outline")
    )
}

@Composable
fun CadenceTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DAYLIGHT -> false
        AppThemeMode.OBSIDIAN -> true
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    val targetScheme = if (darkTheme) CadenceDarkColorScheme else CadenceLightColorScheme
    val colorScheme = animateCadenceColorScheme(targetScheme)
    val extendedColors = if (darkTheme) DarkCadenceColors else LightCadenceColors

    CompositionLocalProvider(LocalCadenceColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CadenceTypography,
            shapes = CadenceShapes,
            content = content
        )
    }
}

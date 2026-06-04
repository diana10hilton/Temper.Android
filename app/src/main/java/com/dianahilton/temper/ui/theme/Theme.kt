package com.dianahilton.temper.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// Material color schemes built from the Temper tokens. We deliberately do NOT
// use dynamicColor — the app should read as "the iOS app," not adopt the
// device wallpaper palette. Components that fall through to Material still land
// on the right colors via these slots.
private val LightMaterialScheme = lightColorScheme(
    primary = TemperGreen,
    onPrimary = Color.White,
    secondary = TemperOrange,
    onSecondary = Color.White,
    tertiary = TemperGreenLight,
    onTertiary = Color.White,
    background = LightTemperColors.pageBg,
    onBackground = LightTemperColors.brown,
    surface = LightTemperColors.card,
    onSurface = LightTemperColors.brown,
    surfaceVariant = LightTemperColors.lightBg,
    onSurfaceVariant = LightTemperColors.earth,
    outline = LightTemperColors.border,
    error = TemperDanger,
    onError = Color.White,
)

private val DarkMaterialScheme = darkColorScheme(
    primary = TemperGreen,
    onPrimary = Color.White,
    secondary = TemperOrange,
    onSecondary = Color.White,
    tertiary = TemperGreenLight,
    onTertiary = Color.White,
    background = DarkTemperColors.pageBg,
    onBackground = DarkTemperColors.brown,
    surface = DarkTemperColors.card,
    onSurface = DarkTemperColors.brown,
    surfaceVariant = DarkTemperColors.lightBg,
    onSurfaceVariant = DarkTemperColors.earth,
    outline = DarkTemperColors.border,
    error = TemperDanger,
    onError = Color.White,
)

@Composable
fun TemperTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val temperColors = if (darkTheme) DarkTemperColors else LightTemperColors
    val materialScheme = if (darkTheme) DarkMaterialScheme else LightMaterialScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, view)
                // Dark icons on the cream light bg, light icons on the forest dark bg.
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalTemperColors provides temperColors) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = TemperTypography,
            shapes = TemperShapes,
            content = content,
        )
    }
}

/**
 * Accessor for Temper design tokens, used the way `MaterialTheme.colorScheme` is.
 * e.g. `Temper.colors.green`, `Temper.type.cardTitle`, `Temper.radii.card`.
 */
object Temper {
    val colors: TemperColors
        @Composable @ReadOnlyComposable get() = LocalTemperColors.current

    val type: TemperType get() = TemperType

    val radii: TemperRadii get() = TemperRadii

    val dimens: TemperDimens get() = TemperDimens
}

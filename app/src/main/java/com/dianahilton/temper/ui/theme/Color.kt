package com.dianahilton.temper.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Design tokens ported verbatim from the iOS source (Temper/Theme.swift, enum `TC`).
// The mandarin/forest palette is identical in light & dark; text/surface colors
// are adaptive pairs that flip with the color scheme.

// ── Palette — mandarin/forest scheme (same in light & dark) ──────────────────
val TemperGreen = Color(0xFF3D6647)
val TemperGreenDark = Color(0xFF2D4A35)
val TemperGreenLight = Color(0xFF527A5C)
val TemperOrange = Color(0xFFE8671A)
val TemperOrangeLight = Color(0xFFF08040)
val TemperOrangeDark = Color(0xFF8B3A1A)

// ── Adaptive text colors ─────────────────────────────────────────────────────
private val BrownLight = Color(0xFF1E1208)
private val BrownDark = Color(0xFFF0E8D8)
private val EarthLight = Color(0xFF5C4030)
private val EarthDark = Color(0xFFB8A898)

// ── Adaptive surface colors ──────────────────────────────────────────────────
private val PageBgLight = Color(0xFFF5EDD8)
private val PageBgDark = Color(0xFF0A1A0F)
private val CardLight = Color(0xFFEDE0C4)
private val CardDark = Color(0xFF112016)
private val LightBgLight = Color(0xFFE8D8BC)
private val LightBgDark = Color(0xFF192B1E)
// iOS applies opacity to the border base color: light .opacity(0.5), dark .opacity(0.8).
private val BorderLight = Color(0xFFC8B090).copy(alpha = 0.5f)
private val BorderDark = Color(0xFF2D5038).copy(alpha = 0.8f)

// Charts flip so bars always contrast the page bg: dark green on cream, pale green on forest.
private val ChartBarLight = TemperGreen
private val ChartBarDark = Color(0xFFA8CCB0)

// ── Semantic colors (used inline across iOS views, not part of `TC`) ─────────
// Validation errors / "taken" username state — iOS uses Color(hex:"C0392B").
val TemperDanger = Color(0xFFC0392B)
// "Available" / success — iOS uses the system .green, which renders as #34C759.
val TemperPositive = Color(0xFF34C759)

/**
 * The full set of Temper semantic colors for a single color scheme, mirroring the
 * iOS `TC` enum. Exposed through [Temper.colors]; screens read `Temper.colors.green`
 * the way iOS code reads `TC.green`.
 */
@Immutable
data class TemperColors(
    val green: Color,
    val greenDark: Color,
    val greenLight: Color,
    val orange: Color,
    val orangeLight: Color,
    val orangeDark: Color,
    val brown: Color,
    val earth: Color,
    val pageBg: Color,
    val card: Color,
    val lightBg: Color,
    val border: Color,
    val chartBar: Color,
    val danger: Color,
    val positive: Color,
    val isLight: Boolean,
)

val LightTemperColors = TemperColors(
    green = TemperGreen,
    greenDark = TemperGreenDark,
    greenLight = TemperGreenLight,
    orange = TemperOrange,
    orangeLight = TemperOrangeLight,
    orangeDark = TemperOrangeDark,
    brown = BrownLight,
    earth = EarthLight,
    pageBg = PageBgLight,
    card = CardLight,
    lightBg = LightBgLight,
    border = BorderLight,
    chartBar = ChartBarLight,
    danger = TemperDanger,
    positive = TemperPositive,
    isLight = true,
)

val DarkTemperColors = TemperColors(
    green = TemperGreen,
    greenDark = TemperGreenDark,
    greenLight = TemperGreenLight,
    orange = TemperOrange,
    orangeLight = TemperOrangeLight,
    orangeDark = TemperOrangeDark,
    brown = BrownDark,
    earth = EarthDark,
    pageBg = PageBgDark,
    card = CardDark,
    lightBg = LightBgDark,
    border = BorderDark,
    chartBar = ChartBarDark,
    danger = TemperDanger,
    positive = TemperPositive,
    isLight = false,
)

val LocalTemperColors = staticCompositionLocalOf { LightTemperColors }

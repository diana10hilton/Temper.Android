package com.dianahilton.temper.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.dianahilton.temper.data.model.ChocolateType

/**
 * Per-type chocolate gradients and badge colors, ported verbatim from the iOS
 * `ChocolateBar.ChocolateType` (Models.swift). These are presentation tokens, so
 * they live in the UI layer rather than on the domain enum (which only knows its
 * stored `raw` value).
 *
 * iOS draws each gradient `.topLeading → .bottomTrailing`; the Compose equivalent
 * is `start = Offset.Zero, end = Offset.Infinite`, which runs the gradient from the
 * top-left to the bottom-right of whatever bounds it fills.
 */

/** The full card/swatch gradient (deep, saturated). */
fun ChocolateType.cardGradient(): Brush = Brush.linearGradient(
    colors = when (this) {
        ChocolateType.DARK -> listOf(Color(0xFF3D2817), Color(0xFF2C1810))
        ChocolateType.MILK -> listOf(Color(0xFF8B6F47), Color(0xFF6B5C4E))
        ChocolateType.WHITE -> listOf(Color(0xFFF5EDE3), Color(0xFFE8DFD4))
    },
    start = Offset.Zero,
    end = Offset.Infinite,
)

/** The lighter thumbnail-placeholder gradient (behind a bar's photo, or in its place). */
fun ChocolateType.thumbGradient(): Brush = Brush.linearGradient(
    colors = when (this) {
        ChocolateType.DARK -> listOf(Color(0xFF5C3D20), Color(0xFF3D2817))
        ChocolateType.MILK -> listOf(Color(0xFFB89060), Color(0xFF8B6F47))
        ChocolateType.WHITE -> listOf(Color(0xFFF5EDE3), Color(0xFFD4C4A8))
    },
    start = Offset.Zero,
    end = Offset.Infinite,
)

/** Solid color for the small type badge overlaid on a bar thumbnail. */
fun ChocolateType.badgeColor(): Color = when (this) {
    ChocolateType.DARK -> Color(0xFF3D2817)
    ChocolateType.MILK -> Color(0xFF8B6F47)
    ChocolateType.WHITE -> Color(0xFFC8B89A)
}

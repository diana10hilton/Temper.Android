package com.dianahilton.temper.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp

import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * The app's standard card chrome, ported from the iOS `cardStyle()` View
 * extension (Theme.swift): `TC.card` fill, 12pt rounded corners, a 1pt
 * `TC.border` stroke, and 14pt inner padding. Defaults read from the current
 * [Temper] theme; pass [fill]/[borderColor]/[radius]/[padding] to vary it.
 */
fun Modifier.cardStyle(
    radius: Dp = TemperRadii.card,
    fill: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    padding: Dp = TemperDimens.cardPadding,
): Modifier = composed {
    val shape: Shape = RoundedCornerShape(radius)
    val resolvedFill = if (fill.isSpecified) fill else Temper.colors.card
    val resolvedBorder = if (borderColor.isSpecified) borderColor else Temper.colors.border
    this
        .clip(shape)
        .background(resolvedFill, shape)
        .border(TemperDimens.hairline, resolvedBorder, shape)
        .padding(padding)
}

/**
 * The green→greenDark horizontal gradient used on primary buttons and nav bars
 * (iOS `LinearGradient(colors:[TC.green,TC.greenDark], .leading → .trailing)`).
 */
@Composable
fun temperGreenGradient(): Brush =
    Brush.horizontalGradient(listOf(Temper.colors.green, Temper.colors.greenDark))

/**
 * Make a full-screen modal swallow any pointer input its own children didn't
 * handle, so taps and gestures can't fall through to the content drawn behind it
 * (tabs, FAB, tab bar). It consumes leftover changes on the **Main** pass — i.e.
 * *after* the modal's descendants (scroll containers, buttons) have already had
 * theirs and consumed what they wanted — so it never steals input from its own
 * content; it only mops up taps that landed on empty areas.
 */
fun Modifier.absorbPointerInput(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Main).changes.forEach { it.consume() }
        }
    }
}

/**
 * Tap handling with no ripple/highlight — the iOS default (a plain-styled `Button`
 * or `.onTapGesture`). Used across the stat tiles and chart bars, which shouldn't
 * flash Material's ripple when tapped.
 */
fun Modifier.noRippleClickable(onClick: () -> Unit): Modifier = composed {
    clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
}

package com.dianahilton.temper.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.dianahilton.temper.ui.theme.Temper

/**
 * Uppercased section heading — 12pt bold green with 1pt tracking. Ported from the
 * iOS `SectionLabel` (SharedComponents.swift); used above every grouped content
 * block (Top Bars, Score Distribution, …).
 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = Temper.type.sectionLabel,
        color = Temper.colors.green,
        modifier = modifier,
    )
}

/**
 * Small pill tag — 11pt semibold earth text on the page background with a hairline
 * border. Ported from the iOS `InlineTag`; used for cacao %, origin, and the first
 * tasting note on a [BarCardView]. Single-line and content-sized so a row of them
 * scrolls horizontally without wrapping.
 */
@Composable
fun InlineTag(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Temper.type.tag,
        color = Temper.colors.earth,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(Temper.radii.small))
            .background(Temper.colors.pageBg)
            .border(Temper.dimens.hairline, Temper.colors.border, RoundedCornerShape(Temper.radii.small))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

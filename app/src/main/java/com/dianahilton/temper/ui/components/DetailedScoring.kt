package com.dianahilton.temper.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dianahilton.temper.data.util.computeOverallRating
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.cardStyle
import com.dianahilton.temper.ui.theme.noRippleClickable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The five-axis detailed scoring panel, ported from iOS `DetailedScoringView`
 * (AddBarView.swift, lines 1471-1571). Five weighted sliders (Look 10, Aroma 15,
 * Flavor 35, Texture 30, Finish 10) feed a weighted "Overall" via
 * [computeOverallRating].
 *
 * The Overall value can be *overridden*: once the user drags the Overall slider,
 * `overrideActive` latches on and detail changes stop driving it (so a manual
 * overall sticks). A "Reset" chip clears the override and re-derives Overall from
 * the weighted detail scores. On first composition, if the supplied overall is
 * already far (>0.2) from the weighted value — e.g. when editing a stored bar —
 * the override latches so we don't clobber the saved number.
 *
 * State is fully hoisted: each axis is a value + `onChange` pair, as is `overall`.
 */
@Composable
fun DetailedScoringView(
    look: Double,
    onLook: (Double) -> Unit,
    aroma: Double,
    onAroma: (Double) -> Unit,
    flavor: Double,
    onFlavor: (Double) -> Unit,
    texture: Double,
    onTexture: (Double) -> Unit,
    finish: Double,
    onFinish: (Double) -> Unit,
    overall: Double,
    onOverall: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    var overrideActive by remember { mutableStateOf(false) }

    // Editing an existing bar whose stored overall diverges from its weighted
    // recompute: keep the stored value rather than snapping it (mirrors onAppear).
    LaunchedEffect(Unit) {
        val weighted = computeOverallRating(look, aroma, flavor, texture, finish)
        if (abs(overall - weighted) > 0.2) overrideActive = true
    }

    // Push a freshly-weighted overall up, unless the user has overridden it. Only
    // one axis changes per call, so the four un-changed args are the live values.
    fun sync(l: Double, a: Double, f: Double, t: Double, fi: Double) {
        if (!overrideActive) onOverall(computeOverallRating(l, a, f, t, fi))
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Detail sliders, grouped in a filled lightBg card.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Temper.radii.medium))
                .background(Temper.colors.lightBg)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ScoreSliderRow("Look", "10 pts", look) { onLook(it); sync(it, aroma, flavor, texture, finish) }
            ScoreSliderRow("Aroma", "15 pts", aroma) { onAroma(it); sync(look, it, flavor, texture, finish) }
            ScoreSliderRow("Flavor", "35 pts", flavor) { onFlavor(it); sync(look, aroma, it, texture, finish) }
            ScoreSliderRow("Texture", "30 pts", texture) { onTexture(it); sync(look, aroma, flavor, it, finish) }
            ScoreSliderRow("Finish", "10 pts", finish) { onFinish(it); sync(look, aroma, flavor, texture, it) }
        }

        // Overall card with the weighted/overridable result.
        Column(
            modifier = Modifier.fillMaxWidth().cardStyle(radius = Temper.radii.medium),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Overall",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = Temper.colors.green,
                )
                Spacer(Modifier.weight(1f))
                if (overrideActive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .noRippleClickable {
                                overrideActive = false
                                onOverall(computeOverallRating(look, aroma, flavor, texture, finish))
                            }
                            .clip(RoundedCornerShape(Temper.radii.small))
                            .background(Temper.colors.green.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Reset overall",
                            tint = Temper.colors.green,
                            modifier = Modifier.size(12.dp),
                        )
                        Text("Reset", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    String.format(Locale.US, "%.1f", overall),
                    style = Temper.type.ratingHuge,
                    color = Temper.colors.orange,
                )
            }
            Slider(
                value = overall.toFloat(),
                onValueChange = {
                    overrideActive = true
                    onOverall((it * 10).roundToInt() / 10.0)
                },
                valueRange = 0f..10f,
                colors = SliderDefaults.colors(
                    thumbColor = Temper.colors.green,
                    activeTrackColor = Temper.colors.green,
                ),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("0 — Unpleasant", fontSize = 11.sp, color = Temper.colors.earth)
                Spacer(Modifier.weight(1f))
                Text("10 — Perfect", fontSize = 11.sp, color = Temper.colors.earth)
            }
        }
    }
}

/**
 * A single weighted score slider (0–10, snapped to 0.1), ported from iOS
 * `ScoreSliderRow` (SharedComponents.swift, lines 1434-1460): label + weight on
 * top, slider + live value below. The continuous slider is rounded to one decimal
 * in [onValueChange] so it snaps like iOS's `step: 0.1` without drawing tick marks.
 */
@Composable
private fun ScoreSliderRow(
    label: String,
    weight: String,
    value: Double,
    onValueChange: (Double) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
            Spacer(Modifier.weight(1f))
            Text(weight, fontSize = 11.sp, color = Temper.colors.earth)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Slider(
                value = value.toFloat(),
                onValueChange = { onValueChange((it * 10).roundToInt() / 10.0) },
                valueRange = 0f..10f,
                colors = SliderDefaults.colors(
                    thumbColor = Temper.colors.green,
                    activeTrackColor = Temper.colors.green,
                ),
                modifier = Modifier.weight(1f),
            )
            Text(
                String.format(Locale.US, "%.1f", value),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Temper.colors.orange,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(36.dp),
            )
        }
    }
}

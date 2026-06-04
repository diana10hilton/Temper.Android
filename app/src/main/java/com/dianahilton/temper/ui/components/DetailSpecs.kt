package com.dianahilton.temper.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.cardStyle
import java.util.Locale

/**
 * One labelled spec in the bar-detail grid (Cacao, Type, Origin, …). Ported from the
 * iOS `SpecCell` (Theme.swift): a small uppercased green caption over a 17pt bold
 * value, on the standard card chrome. [modifier] carries the grid cell's weight.
 */
@Composable
fun SpecCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .cardStyle(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(label.uppercase(), style = Temper.type.microLabel, color = Temper.colors.green)
        Text(
            value,
            style = Temper.type.value,
            color = Temper.colors.brown,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The per-axis tasting-score breakdown, ported verbatim from the shared iOS
 * `ScoreBreakdownView` (SharedComponents.swift) so the personal and community detail
 * screens render identically. Five weighted axes (Look & Snap 10, Aroma 15, Flavor 35,
 * Texture & Mouthfeel 30, Finish 10); each row shows a label + weight, a 0–10 progress
 * bar, and the score (or "—"). The whole section is hidden unless at least one axis
 * has a stored value (legacy bars saved before the breakdown existed show nothing).
 */
@Composable
fun ScoreBreakdownView(
    look: Double?,
    aroma: Double?,
    flavor: Double?,
    texture: Double?,
    finish: Double?,
    modifier: Modifier = Modifier,
) {
    val axes = listOf(
        Triple("Look & Snap", look, 10),
        Triple("Aroma", aroma, 15),
        Triple("Flavor", flavor, 35),
        Triple("Texture & Mouthfeel", texture, 30),
        Triple("Finish", finish, 10),
    )
    if (axes.none { it.second != null }) return

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel("Score Breakdown")
        Column(
            Modifier
                .fillMaxWidth()
                .cardStyle(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            axes.forEach { (label, value, weight) ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(label, style = Temper.type.bodySemibold, color = Temper.colors.brown)
                        Text(
                            "$weight pts",
                            style = Temper.type.caption.copy(fontSize = 11.sp),
                            color = Temper.colors.earth,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .width(120.dp)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(Temper.colors.lightBg),
                    ) {
                        val fraction = ((value ?: 0.0) / 10.0).toFloat().coerceIn(0f, 1f)
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction)
                                .clip(CircleShape)
                                .background(Temper.colors.green),
                        )
                    }
                    Text(
                        value?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                        style = Temper.type.value.copy(fontSize = 15.sp),
                        color = Temper.colors.orange,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(40.dp),
                    )
                }
            }
        }
    }
}

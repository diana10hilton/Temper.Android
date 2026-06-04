package com.dianahilton.temper.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.TemperGreen
import com.dianahilton.temper.ui.theme.noRippleClickable
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * One of the eight flavour families on the taste wheel. Each owns a light/dark
 * colour pair (the wheel uses whichever matches the active scheme) and three
 * specific notes. Ported from iOS `TasteWheelView`'s `flavorCategories`.
 */
data class FlavorCategory(
    val name: String,
    val lightColor: Long,
    val darkColor: Long,
    val notes: List<String>,
)

/** The 8 flavour families, hex values verbatim from iOS `TasteWheelView.swift`. */
val flavorCategories: List<FlavorCategory> = listOf(
    FlavorCategory("Fruity", 0xFFC8506B, 0xFFD4607A, listOf("citrus", "berry", "tropical")),
    FlavorCategory("Floral", 0xFF9B6BA8, 0xFFAB7DB8, listOf("rose", "jasmine", "honey")),
    FlavorCategory("Nutty", 0xFFA67C52, 0xFFB88E64, listOf("almond", "hazelnut", "walnut")),
    FlavorCategory("Earthy", 0xFF5A7A4B, 0xFF6C8C5D, listOf("woody", "mushroom", "tobacco")),
    FlavorCategory("Spicy", 0xFFD4783A, 0xFFE08A4C, listOf("cinnamon", "pepper", "ginger")),
    FlavorCategory("Sweet", 0xFFC9A030, 0xFFD5B042, listOf("caramel", "vanilla", "toffee")),
    FlavorCategory("Roasted", 0xFF6B4226, 0xFF8B6240, listOf("coffee", "cocoa", "smoky")),
    FlavorCategory("Creamy", 0xFFB8956B, 0xFFC8A57B, listOf("butter", "milk", "velvety")),
)

/** All 32 selectable tokens: the 8 family names (lowercased) plus their 24 notes. */
val allFlavorNotes: List<String> = flavorCategories.flatMap { listOf(it.name.lowercase()) + it.notes }

// Wheel geometry in a fixed 304-unit design space (radii match iOS exactly).
private const val WHEEL_DP = 304f
private const val OUTER_R = 152f
private const val MID_R = 97f
private const val INNER_R = 40f
private const val CAT_SPAN = 45f   // degrees per family (8 × 45 = 360)
private const val NOTE_SPAN = 15f  // degrees per note (3 per family)
private const val START_DEG = -90f // family 0 begins at 12 o'clock
private const val GAP = 1.5f       // angular separator between segments

/**
 * The interactive flavour wheel from iOS `TasteWheelView.swift`. An inner ring of
 * eight coloured family wedges surrounds a "FLAVOR" hub; an outer ring splits each
 * family into its three notes. Tapping any wedge or note toggles the matching token
 * in [selectedNotes] via [onToggle]; selected segments render at full colour,
 * unselected ones are muted. Chosen tokens also appear as removable chips below.
 *
 * Rendering is done in a 304×304 [Canvas]; all geometry is computed in the design
 * space above and scaled to the actual canvas size, so hit-testing and drawing stay
 * in lockstep at any density.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TasteWheelView(
    selectedNotes: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Temper.colors
    val isLight = colors.isLight
    val brown = colors.brown
    val pageBg = colors.pageBg
    val measurer = rememberTextMeasurer()

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(
                modifier = Modifier
                    .size(304.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            hitTest(offset, size.width.toFloat())?.let(onToggle)
                        }
                    },
            ) {
                val scale = size.minDimension / WHEEL_DP
                val c = center
                val innerRpx = INNER_R * scale
                val midRpx = MID_R * scale
                val outerRpx = OUTER_R * scale
                val stroke = Stroke(width = 1f)
                val hairline = Color.Black.copy(alpha = 0.08f)

                flavorCategories.forEachIndexed { i, cat ->
                    val catColor = Color(if (isLight) cat.lightColor else cat.darkColor)
                    val catStart = START_DEG + i * CAT_SPAN

                    // Inner ring: the family wedge (selectable via its lowercased name).
                    val catSelected = cat.name.lowercase() in selectedNotes
                    val catPath = donutPath(c, innerRpx, midRpx, catStart + GAP / 2, CAT_SPAN - GAP)
                    drawPath(catPath, color = if (catSelected) catColor else catColor.copy(alpha = 0.4f))
                    drawPath(catPath, color = hairline, style = stroke)
                    drawWheelLabel(
                        measurer, cat.name, (catStart + CAT_SPAN / 2).toDouble(),
                        (INNER_R + MID_R) / 2f * scale, c, 10.sp, FontWeight.Bold, Color.White,
                    )

                    // Outer ring: the three notes within this family.
                    cat.notes.forEachIndexed { j, note ->
                        val noteSelected = note in selectedNotes
                        val nStart = catStart + j * NOTE_SPAN
                        val notePath = donutPath(c, midRpx + 2f * scale, outerRpx, nStart + GAP / 2, NOTE_SPAN - GAP)
                        drawPath(notePath, color = if (noteSelected) catColor else catColor.copy(alpha = 0.18f))
                        drawPath(notePath, color = hairline, style = stroke)
                        drawWheelLabel(
                            measurer, note, (nStart + NOTE_SPAN / 2).toDouble(),
                            (MID_R + 2f + OUTER_R) / 2f * scale, c, 9.sp, FontWeight.SemiBold,
                            if (noteSelected) Color.White else brown,
                        )
                    }
                }

                // Punch out the centre so the "FLAVOR" hub sits on the page colour.
                drawCircle(color = pageBg, radius = innerRpx, center = c)
            }

            // Centre hub overlay (static, so taps fall through to the Canvas below).
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Filled.Eco,
                    contentDescription = null,
                    tint = colors.green.copy(alpha = 0.45f),
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    "FLAVOR",
                    fontSize = 7.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.5.sp,
                    color = colors.earth.copy(alpha = 0.45f),
                )
            }
        }

        if (selectedNotes.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Stable order following the wheel, not the Set's iteration order.
                allFlavorNotes.filter { it in selectedNotes }.forEach { note ->
                    SelectedNoteChip(note, isLight) { onToggle(note) }
                }
            }
        }
    }
}

/** A removable capsule for a chosen note, coloured by its family (iOS selectedChips). */
@Composable
private fun SelectedNoteChip(note: String, isLight: Boolean, onRemove: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colorForNote(note, isLight))
            .noRippleClickable(onRemove)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            note.replaceFirstChar { it.uppercase() },
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
        Icon(Icons.Filled.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(12.dp))
    }
}

/** Family colour for a token (matching name or note); falls back to green if unknown. */
private fun colorForNote(note: String, isLight: Boolean): Color {
    val cat = flavorCategories.firstOrNull { it.name.equals(note, ignoreCase = true) || note in it.notes }
        ?: return TemperGreen
    return Color(if (isLight) cat.lightColor else cat.darkColor)
}

/** Build a donut-segment path between [innerR] and [outerR] sweeping clockwise. */
private fun donutPath(center: Offset, innerR: Float, outerR: Float, startDeg: Float, sweepDeg: Float): Path {
    val path = Path()
    val outerRect = Rect(center.x - outerR, center.y - outerR, center.x + outerR, center.y + outerR)
    val innerRect = Rect(center.x - innerR, center.y - innerR, center.x + innerR, center.y + innerR)
    path.arcTo(outerRect, startDeg, sweepDeg, forceMoveTo = true)
    path.arcTo(innerRect, startDeg + sweepDeg, -sweepDeg, forceMoveTo = false)
    path.close()
    return path
}

/**
 * Draw a radial label centred at ([angleDeg], [radius]) from [center], rotated to
 * read along the spoke. Labels on the left half (90°–270°) are flipped 180° so they
 * stay upright, mirroring iOS's `normDeg` check.
 */
private fun DrawScope.drawWheelLabel(
    measurer: TextMeasurer,
    text: String,
    angleDeg: Double,
    radius: Float,
    center: Offset,
    fontSize: TextUnit,
    weight: FontWeight,
    color: Color,
) {
    val layout = measurer.measure(text, style = TextStyle(fontSize = fontSize, fontWeight = weight, color = color))
    val rad = Math.toRadians(angleDeg)
    val px = center.x + radius * cos(rad).toFloat()
    val py = center.y + radius * sin(rad).toFloat()
    val norm = ((angleDeg % 360) + 360) % 360
    val rot = (if (norm in 90.0..270.0) angleDeg + 180 else angleDeg).toFloat()
    rotate(degrees = rot, pivot = Offset(px, py)) {
        drawText(layout, topLeft = Offset(px - layout.size.width / 2f, py - layout.size.height / 2f))
    }
}

/**
 * Map a tap to the token under it, or null if it landed in the hub/gap. Works in the
 * 304-unit design space so it matches [donutPath]: inner ring → family name, outer
 * ring → the note, computed from the radius and the angle relative to [START_DEG].
 */
private fun hitTest(offset: Offset, canvasSize: Float): String? {
    val scale = canvasSize / WHEEL_DP
    val cx = canvasSize / 2f
    val cy = canvasSize / 2f
    val dx = offset.x - cx
    val dy = offset.y - cy
    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat() / scale
    val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
    val rel = ((angle - START_DEG) % 360 + 360) % 360
    val catIndex = (rel / CAT_SPAN).toInt().coerceIn(0, flavorCategories.lastIndex)
    return when {
        dist in INNER_R..MID_R -> flavorCategories[catIndex].name.lowercase()
        dist in MID_R..OUTER_R -> {
            val within = rel - catIndex * CAT_SPAN
            val noteIndex = (within / NOTE_SPAN).toInt().coerceIn(0, 2)
            flavorCategories[catIndex].notes[noteIndex]
        }
        else -> null
    }
}

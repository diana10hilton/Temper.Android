package com.dianahilton.temper.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dianahilton.temper.data.model.ProfileFilter
import com.dianahilton.temper.data.util.BarStatsCalculator
import com.dianahilton.temper.ui.components.SectionLabel
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable
import kotlin.math.roundToInt

/**
 * The Timeline chart, ported from iOS `TimelineSection`: a row of one bar per year
 * (only shown when there's more than one year of history), and — when a year is
 * expanded — a panel breaking that year down into 12 monthly bars.
 *
 * Tapping a year selects it and toggles the month panel, driving a
 * [ProfileFilter.Year]; tapping a month toggles a [ProfileFilter.YearMonth]. The
 * selected/expanded year is local UI state (mirroring iOS's `@State`), kept in sync
 * with the available years by [LaunchedEffect] the way iOS's `syncTimelineDefaults`
 * runs on appear / when the bar count changes. Single-year histories auto-expand so
 * the month breakdown is the initial view.
 */
@Composable
fun TimelineSection(
    stats: HomeStats,
    activeFilter: ProfileFilter,
    onFilterChange: (ProfileFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedYear by remember { mutableStateOf("") }
    var expandedYear by remember { mutableStateOf("") }
    val years = stats.sortedYears

    // iOS syncTimelineDefaults (onAppear + onChange bars.count). Keying on the year
    // set re-runs it whenever the years change, and on first composition.
    LaunchedEffect(years) {
        if (years.size == 1) {
            val only = years.first()
            selectedYear = only
            if (expandedYear != only) expandedYear = only
        } else if (years.isNotEmpty() && selectedYear.isEmpty()) {
            selectedYear = years.last()
        } else if (years.size > 1 && selectedYear !in years) {
            selectedYear = years.last()
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .background(Temper.colors.pageBg)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Timeline")
            Spacer(Modifier.weight(1f))
            if (selectedYear.isNotEmpty()) {
                val c = stats.timelineByYear[selectedYear] ?: 0
                Text(
                    "$c bar${if (c == 1) "" else "s"} in $selectedYear",
                    style = Temper.type.label,
                    color = Temper.colors.earth,
                )
            }
        }

        if (stats.timelineByYear.isEmpty()) {
            Text(
                "Log your first bar to start your timeline!",
                style = Temper.type.caption,
                color = Temper.colors.earth,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
            )
        } else {
            // With a single year the year selector is just one bar — skip it and let
            // syncTimelineDefaults pre-expand the month breakdown instead.
            if (years.size > 1) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    years.forEach { year ->
                        YearBar(
                            year = year,
                            count = stats.timelineByYear[year] ?: 0,
                            maxCount = stats.maxYearCount,
                            isSelected = selectedYear == year,
                            isExpanded = expandedYear == year,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        ) {
                            val wasExpanded = expandedYear == year
                            selectedYear = year
                            expandedYear = if (wasExpanded) "" else year
                            onFilterChange(
                                if (wasExpanded) ProfileFilter.None else ProfileFilter.Year(year),
                            )
                        }
                    }
                }
            }

            // Hint: only while nothing is expanded and there are multiple years
            // (single-year history auto-expands, so the hint would be misleading).
            if (expandedYear.isEmpty() && years.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.TouchApp,
                        contentDescription = null,
                        tint = Temper.colors.earth.copy(alpha = 0.5f),
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        "Tap a year to break down by month",
                        style = Temper.type.caption.copy(fontSize = 11.sp),
                        color = Temper.colors.earth.copy(alpha = 0.5f),
                    )
                }
            }

            if (expandedYear.isNotEmpty()) {
                val months = stats.monthCountsByYear[expandedYear] ?: emptyMap()
                val maxM = months.values.maxOrNull() ?: 0
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Temper.radii.medium))
                        .background(Temper.colors.lightBg)
                        .border(
                            Temper.dimens.hairline,
                            Temper.colors.border,
                            RoundedCornerShape(Temper.radii.medium),
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "$expandedYear by month",
                            style = Temper.type.caption.copy(fontWeight = FontWeight.Bold),
                            color = Temper.colors.brown,
                        )
                        Spacer(Modifier.weight(1f))
                        // Collapse back to the year view — only meaningful when
                        // there's more than one year to fall back to.
                        if (years.size > 1) {
                            Box(
                                Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Temper.colors.lightBg)
                                    .noRippleClickable {
                                        expandedYear = ""
                                        selectedYear = ""
                                        onFilterChange(ProfileFilter.None)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.KeyboardArrowUp,
                                    contentDescription = "Collapse to year view",
                                    tint = Temper.colors.earth,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(80.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        BarStatsCalculator.MONTH_ORDER.forEach { m ->
                            val cnt = months[m] ?: 0
                            val selected = activeFilter is ProfileFilter.YearMonth &&
                                activeFilter.year == expandedYear && activeFilter.month == m
                            MonthBar(
                                month = m,
                                count = cnt,
                                maxCount = maxM,
                                isSelected = selected,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            ) {
                                if (cnt > 0) {
                                    onFilterChange(
                                        if (selected) ProfileFilter.Year(expandedYear)
                                        else ProfileFilter.YearMonth(expandedYear, m),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearBar(
    year: String,
    count: Int,
    maxCount: Int,
    isSelected: Boolean,
    isExpanded: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val barH: Dp = if (maxCount <= 0 || count <= 0) {
        36.dp
    } else {
        (count.toFloat() / maxCount * 100f).roundToInt().coerceIn(36, 120).dp
    }
    Column(
        modifier.noRippleClickable(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "$count",
            style = Temper.type.label.copy(fontWeight = FontWeight.Bold),
            color = if (isSelected) Temper.colors.brown else Temper.colors.earth.copy(alpha = 0.5f),
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .fillMaxWidth()
                .height(barH)
                .clip(RoundedCornerShape(8.dp))
                .then(
                    if (isExpanded) {
                        Modifier.background(
                            // iOS: bottom = orange, top = orangeLight.
                            Brush.verticalGradient(
                                listOf(Temper.colors.orangeLight, Temper.colors.orange),
                            ),
                        )
                    } else {
                        Modifier.background(Temper.colors.chartBar)
                    },
                ),
        ) {
            Icon(
                if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (isExpanded) 0.9f else if (isSelected) 0.6f else 0.35f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(14.dp),
            )
        }
        Text(
            year.takeLast(2),
            style = Temper.type.tag.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            ),
            color = if (isSelected) Temper.colors.greenDark else Temper.colors.earth,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun MonthBar(
    month: String,
    count: Int,
    maxCount: Int,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier.noRippleClickable(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        if (count > 0) {
            val barH = (count.toFloat() / maxCount * 60f).roundToInt().coerceIn(14, 60).dp
            Box(contentAlignment = Alignment.TopCenter) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(barH)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isSelected) Temper.colors.orange else Temper.colors.chartBar),
                )
                Text(
                    "$count",
                    style = Temper.type.badge,
                    color = Color.White,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Temper.colors.border),
            )
        }
        Text(
            month.take(1),
            style = Temper.type.badge.copy(fontWeight = FontWeight.SemiBold),
            color = when {
                isSelected -> Temper.colors.orange
                count > 0 -> Temper.colors.greenDark
                else -> Temper.colors.earth.copy(alpha = 0.4f)
            },
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

package com.dianahilton.temper.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dianahilton.temper.data.model.ProfileFilter
import com.dianahilton.temper.ui.components.SectionLabel
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable

/**
 * The Score Distribution histogram, ported from iOS `ScoreDistributionSection`: one
 * bar per integer bucket 0–10 (ratings are floored, so "8" holds 8.0–8.9). Tapping a
 * non-empty bar toggles a [ProfileFilter.Score] drill-down; the selected bar turns
 * orange. Empty buckets render as a thin baseline tick.
 */
@Composable
fun ScoreDistributionSection(
    stats: HomeStats,
    hasBars: Boolean,
    activeFilter: ProfileFilter,
    onFilterChange: (ProfileFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(Temper.colors.pageBg)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionLabel("Score Distribution")
        if (!hasBars) {
            Text("No bars logged yet.", style = Temper.type.caption, color = Temper.colors.earth)
        } else {
            val dist = stats.scoreDistribution
            val maxCount = maxOf(dist.values.maxOrNull() ?: 1, 1)
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(110.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                for (bucket in 0..10) {
                    val count = dist[bucket] ?: 0
                    val barH = maxOf(4f, count.toFloat() / maxCount * 80f).dp
                    val isSelected = activeFilter is ProfileFilter.Score && activeFilter.score == bucket
                    Column(
                        Modifier
                            .weight(1f)
                            .noRippleClickable {
                                if (count > 0) {
                                    onFilterChange(
                                        if (isSelected) ProfileFilter.None else ProfileFilter.Score(bucket),
                                    )
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (count > 0) {
                            Text(
                                "$count",
                                style = Temper.type.badge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isSelected) Temper.colors.orange else Temper.colors.earth,
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(barH)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    when {
                                        isSelected -> Temper.colors.orange
                                        count > 0 -> Temper.colors.chartBar
                                        else -> Temper.colors.border
                                    },
                                ),
                        )
                        Text(
                            "$bucket",
                            style = Temper.type.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                            color = if (isSelected) Temper.colors.orange else Temper.colors.earth,
                        )
                    }
                }
            }
        }
    }
}

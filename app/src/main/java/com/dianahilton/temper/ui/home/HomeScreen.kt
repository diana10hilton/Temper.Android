package com.dianahilton.temper.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.ProfileFilter
import com.dianahilton.temper.data.model.ProfileFilterSource
import com.dianahilton.temper.data.util.BarStatsCalculator
import com.dianahilton.temper.ui.components.BarCardView
import com.dianahilton.temper.ui.components.SectionLabel
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable

/**
 * The My Bars (Profile) home tab, ported from iOS `HomeScrollView`: a scrolling
 * column of the app header, the green profile/stats card, the three interactive
 * chart sections (Timeline, Origins, Score Distribution), and the Top Bars list.
 *
 * The charts share one [activeFilter]: tapping a year/month, an origin, or a score
 * bucket drills the list down, and the matching bars render inline directly beneath
 * whichever section owns the filter ([ProfileFilter.source]). With no filter active,
 * Top Bars shows instead; with one active, it's replaced by the inline matches.
 *
 * [onOpenSettings] is temporarily wired to the header's gear so the auth round-trip
 * stays reachable until the real SettingsView lands; the bell (notifications) and
 * the Following/Followers/Tried/Want-to-Try/View-all actions are no-op stubs that
 * later slices fill in.
 */
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenBar: (ChocolateBar) -> Unit,
    onOpenWishlist: () -> Unit = {},
    onOpenFullList: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    var activeFilter by remember { mutableStateOf<ProfileFilter>(ProfileFilter.None) }
    Box(
        modifier
            .fillMaxSize()
            .background(Temper.colors.pageBg),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            AppHeaderBar(
                unreadCount = 0, // unread badge wiring is a follow-on (needs a read marker)
                onBell = onOpenNotifications,
                onSettings = onOpenSettings,
            )
            ProfileHeader(state, onOpenFullList = onOpenFullList, onOpenWishlist = onOpenWishlist)
            HorizontalDivider(color = Temper.colors.border)
            when {
                state.isLoading && state.bars.isEmpty() -> LoadingSection()
                state.error != null && state.bars.isEmpty() ->
                    ErrorSection(state.error!!, onRetry = viewModel::retry)
                else -> {
                    val stats = state.stats
                    val onFilterChange: (ProfileFilter) -> Unit = { activeFilter = it }
                    val clearFilter = { activeFilter = ProfileFilter.None }

                    TimelineSection(stats, activeFilter, onFilterChange)
                    if (activeFilter.source == ProfileFilterSource.TIMELINE) {
                        InlineFilteredBars(stats.topBars, activeFilter, clearFilter, onOpenBar)
                    }

                    HorizontalDivider(color = Temper.colors.border)
                    OriginsMapSection(stats, activeFilter, onFilterChange)
                    if (activeFilter.source == ProfileFilterSource.MAP) {
                        InlineFilteredBars(stats.topBars, activeFilter, clearFilter, onOpenBar)
                    }

                    HorizontalDivider(color = Temper.colors.border)
                    ScoreDistributionSection(
                        stats = stats,
                        hasBars = state.bars.isNotEmpty(),
                        activeFilter = activeFilter,
                        onFilterChange = onFilterChange,
                    )
                    if (activeFilter.source == ProfileFilterSource.SCORE) {
                        InlineFilteredBars(stats.topBars, activeFilter, clearFilter, onOpenBar)
                    }

                    if (activeFilter == ProfileFilter.None) {
                        HorizontalDivider(color = Temper.colors.border)
                        TopBarsSection(
                            topBars = stats.topBars,
                            hasBars = state.bars.isNotEmpty(),
                            onViewAll = onOpenFullList,
                            onOpenBar = onOpenBar,
                        )
                    } else {
                        Spacer(Modifier.height(100.dp))
                    }
                }
            }
        }
    }
}

// ── Inline filtered bars (shown under whichever chart owns the active filter) ──

/** iOS `HomeScrollView.filteredBars`: filter the rating-sorted [topBars] by the
 *  active drill-down. Origins/years prefix-match the stored fields; score floors. */
private fun filterBars(topBars: List<ChocolateBar>, filter: ProfileFilter): List<ChocolateBar> =
    when (filter) {
        ProfileFilter.None -> emptyList()
        is ProfileFilter.Origin -> topBars.filter { it.origin == filter.origin }
        is ProfileFilter.Score -> topBars.filter { it.rating.toInt() == filter.score } // 8 → 8.0–8.9
        is ProfileFilter.Year -> topBars.filter { it.date.startsWith(filter.year) }
        is ProfileFilter.YearMonth -> {
            val mm = monthNumber(filter.month) ?: return emptyList()
            topBars.filter { it.date.startsWith("${filter.year}-$mm") }
        }
    }

/** "Jan" → "01", matching iOS `filteredBars`' month-name lookup. */
private fun monthNumber(month: String): String? {
    val idx = BarStatsCalculator.MONTH_ORDER.indexOf(month)
    return if (idx < 0) null else (idx + 1).toString().padStart(2, '0')
}

/**
 * The filtered-bars strip, ported from iOS `inlineFilteredBars`: a leading divider,
 * a header row naming the active filter with a clear (✕) button, then the matching
 * [BarCardView]s (or an empty-state line). Rendered only while a filter is active.
 */
@Composable
private fun InlineFilteredBars(
    topBars: List<ChocolateBar>,
    filter: ProfileFilter,
    onClear: () -> Unit,
    onOpenBar: (ChocolateBar) -> Unit,
) {
    val matches = filterBars(topBars, filter)
    Column(
        Modifier
            .fillMaxWidth()
            .background(Temper.colors.pageBg)
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HorizontalDivider(color = Temper.colors.border)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.FilterAlt,
                    contentDescription = null,
                    tint = Temper.colors.green,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    filter.label,
                    style = Temper.type.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = Temper.colors.brown,
                )
            }
            Spacer(Modifier.weight(1f))
            Icon(
                Icons.Filled.Cancel,
                contentDescription = "Clear filter",
                tint = Temper.colors.earth.copy(alpha = 0.5f),
                modifier = Modifier
                    .size(18.dp)
                    .noRippleClickable(onClear),
            )
        }
        if (matches.isEmpty()) {
            Text(
                "No bars match this filter",
                style = Temper.type.body,
                color = Temper.colors.earth,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
            )
        } else {
            Column(
                Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                matches.forEach { bar ->
                    BarCardView(bar = bar) { onOpenBar(bar) }
                }
            }
        }
    }
}

// ── App header ───────────────────────────────────────────────────────────────

@Composable
private fun AppHeaderBar(unreadCount: Int, onBell: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Temper.colors.pageBg)
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The CacaoPod AppLogo asset isn't ported yet — the wordmark stands in for
        // now (logo is a deferred asset task), matching the iOS 20pt heavy brown.
        Text(
            "Temper",
            style = Temper.type.screenTitle.copy(fontSize = 20.sp),
            color = Temper.colors.brown,
        )
        Spacer(Modifier.weight(1f))
        HeaderCircleButton(Icons.Filled.Notifications, "Notifications", unreadCount, onBell)
        Spacer(Modifier.width(12.dp))
        HeaderCircleButton(Icons.Filled.Settings, "Settings", 0, onSettings)
    }
}

@Composable
private fun HeaderCircleButton(
    icon: ImageVector,
    contentDescription: String,
    badgeCount: Int,
    onClick: () -> Unit,
) {
    Box(contentAlignment = Alignment.TopEnd) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Temper.colors.card)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription, tint = Temper.colors.brown, modifier = Modifier.size(16.dp))
        }
        if (badgeCount > 0) {
            Box(
                Modifier
                    .offset(x = 4.dp, y = (-4).dp)
                    .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                    .clip(CircleShape)
                    .background(Color.Red)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$badgeCount",
                    style = Temper.type.badge.copy(fontSize = 10.sp),
                    color = Color.White,
                )
            }
        }
    }
}

// ── Profile + stats card ─────────────────────────────────────────────────────

/** One stat tile's identity + the info copy shown when it's tapped. */
private enum class StatTip(val title: String, val message: String) {
    Cacao("Favorite Bar %", "Your highest-rated cacao percentage."),
    Notes("Top Tasting Notes", "Your highest-scoring tasting notes."),
    Origin("Top Rated Origin", "Your highest-rated bean origin."),
    Streak("Since Last Tasting", "Time since you last logged a bar."),
    Brand("Most Tried Brand", "Your most-logged brand."),
    TopBrand("Top Rated Brand", "The brand with your highest average rating."),
}

private data class StatSpec(val value: String, val label: String, val tip: StatTip)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileHeader(
    state: HomeUiState,
    onOpenFullList: () -> Unit = {},
    onOpenWishlist: () -> Unit = {},
) {
    var activeTip by remember { mutableStateOf<StatTip?>(null) }
    val profile = state.profile
    val stats = state.stats

    Column(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(
                    colors = listOf(Temper.colors.green, Temper.colors.greenDark),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            )
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Avatar + name + follow counts
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(initials = profile.initials, avatarURL = profile.avatarURL)
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Text(
                        profile.displayName.ifEmpty { profile.username ?: profile.email },
                        style = Temper.type.cardTitle.copy(fontSize = 20.sp),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (profile.bio.isNotEmpty()) {
                        Text(
                            profile.bio,
                            style = Temper.type.caption,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                    Row(
                        Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        CountLabel(state.followingCount, "Following") { /* FollowingView — slice 4g */ }
                        CountLabel(state.followerCount, "Followers") { /* FollowingView — slice 4g */ }
                    }
                }
            }
        }

        // Stats group A — 3 equal columns (favCacao, favOrigin, sinceLastTasting),
        // filling left-to-right with empty trailing slots, matching iOS's 3-wide
        // LazyVGrid. sinceLastTasting is always present.
        val groupA = buildList {
            stats.favCacao?.let { add(StatSpec("$it%", "Fav Cacao", StatTip.Cacao)) }
            stats.favOrigin?.let { add(StatSpec(it, "Top Rated Origin", StatTip.Origin)) }
            add(StatSpec(stats.sinceLastTasting, "Since Last Tasting", StatTip.Streak))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0 until 3) {
                val spec = groupA.getOrNull(i)
                if (spec != null) {
                    StatCell(spec.value, spec.label, Modifier.weight(1f)) { activeTip = spec.tip }
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        // Stats group B — most-tried + top-rated brand (both present or both absent,
        // since they share the "has any branded bar" guard). Equal-width like iOS's
        // HStack; rendered only when present so an empty row adds no stray gap.
        val groupB = buildList {
            stats.mostTriedBrand?.let { add(StatSpec(it.name, "Most Tried Brand", StatTip.Brand)) }
            stats.topRatedBrand?.let { add(StatSpec(it, "Top Rated Brand", StatTip.TopBrand)) }
        }
        if (groupB.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                groupB.forEach { spec ->
                    StatCell(spec.value, spec.label, Modifier.weight(1f)) { activeTip = spec.tip }
                }
            }
        }

        // Top tasting notes as wrapping capsules.
        if (stats.topNotes.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { activeTip = StatTip.Notes },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "TOP NOTES",
                    style = Temper.type.badge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
                    color = Color.White.copy(alpha = 0.5f),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    stats.topNotes.forEach { note ->
                        Text(
                            note,
                            style = Temper.type.label,
                            color = Color.White,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        // Action buttons
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NavBtn(Icons.Filled.Check, "Tried (${state.bars.size})", Modifier.weight(1f), onClick = onOpenFullList)
            NavBtn(Icons.Filled.Bookmark, "Want to Try (${state.wishlistCount})", Modifier.weight(1f), onClick = onOpenWishlist)
        }
    }

    activeTip?.let { tip ->
        AlertDialog(
            onDismissRequest = { activeTip = null },
            confirmButton = {
                TextButton(onClick = { activeTip = null }) { Text("OK") }
            },
            title = { Text(tip.title) },
            text = { Text(tip.message) },
        )
    }
}

@Composable
private fun Avatar(initials: String, avatarURL: String?) {
    Box(
        Modifier
            .size(68.dp)
            .clip(CircleShape)
            .background(Temper.colors.orange),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initials.ifEmpty { "?" },
            style = Temper.type.ratingLarge.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
        )
        // Drawn over the initials; transparent until/unless the avatar loads, so a
        // null URL or a load failure simply leaves the initials showing.
        if (avatarURL != null) {
            AsyncImage(
                model = avatarURL,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun CountLabel(count: Int, label: String, onClick: () -> Unit) {
    Row(
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        ),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$count", style = Temper.type.bodySemibold, color = Color.White)
        Text(label, style = Temper.type.body, color = Color.White.copy(alpha = 0.7f))
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(Temper.radii.small))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            value,
            style = Temper.type.body.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            label.uppercase(),
            style = Temper.type.badge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
            color = Color.White.copy(alpha = 0.5f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun NavBtn(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(Temper.radii.card))
            .background(Color.White.copy(alpha = 0.22f))
            .border(Temper.dimens.hairline, Color.White.copy(alpha = 0.4f), RoundedCornerShape(Temper.radii.card))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Text(label, style = Temper.type.caption.copy(fontWeight = FontWeight.Bold), color = Color.White)
    }
}

// ── Top Bars ─────────────────────────────────────────────────────────────────

@Composable
private fun TopBarsSection(
    topBars: List<ChocolateBar>,
    hasBars: Boolean,
    onViewAll: () -> Unit,
    onOpenBar: (ChocolateBar) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Temper.colors.pageBg)
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Top Bars")
            Spacer(Modifier.weight(1f))
            if (hasBars) {
                Text(
                    "View all →",
                    style = Temper.type.caption.copy(fontWeight = FontWeight.Bold),
                    color = Temper.colors.orange,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onViewAll,
                    ),
                )
            }
        }
        if (!hasBars) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = null,
                    tint = Temper.colors.green.copy(alpha = 0.3f),
                    modifier = Modifier.size(36.dp),
                )
                Text("No bars yet!", style = Temper.type.cardTitle, color = Temper.colors.brown)
                Text(
                    "Tap + to log your first bar.",
                    style = Temper.type.caption,
                    color = Temper.colors.earth,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            topBars.take(5).forEach { bar ->
                BarCardView(bar = bar) { onOpenBar(bar) }
            }
        }
    }
}

// ── Loading / error sections (below the profile card on first load) ──────────

@Composable
private fun LoadingSection() {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Temper.colors.pageBg)
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = Temper.colors.green)
    }
}

@Composable
private fun ErrorSection(message: String, onRetry: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Temper.colors.pageBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onRetry,
            )
            .padding(horizontal = 20.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(message, style = Temper.type.body, color = Temper.colors.earth, textAlign = TextAlign.Center)
        Text(
            "Tap to retry",
            style = Temper.type.caption.copy(fontWeight = FontWeight.Bold),
            color = Temper.colors.orange,
        )
    }
}

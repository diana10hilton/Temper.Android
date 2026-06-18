package com.dianahilton.temper.ui.discover

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.model.AffiliateOffer
import com.dianahilton.temper.data.model.BarStats
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.data.model.RecommendationGroup
import com.dianahilton.temper.data.model.TastingFlight
import com.dianahilton.temper.data.model.TopBarOfMonth
import com.dianahilton.temper.ui.components.ScoreBreakdownView
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The Discover tab, ported from iOS `DiscoverView`: an editorial scroll of the
 * month's top community bar, personalized "picked for you" recommendation groups,
 * and curated tasting flights. Serif (Georgia) titles are approximated with the
 * platform serif family.
 *
 * The affiliate "Shop" actions open the moderator-curated URL in the browser (iOS
 * presents an in-app Safari sheet). Navigation into the community-bar and flight
 * *detail* screens is deferred to their own slices (4e / flight detail); the cards
 * render fully and the save + shop affordances work.
 */
@Composable
fun DiscoverScreen(
    modifier: Modifier = Modifier,
    viewModel: DiscoverViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val openUrl: (String?) -> Unit = { url ->
        AffiliateOffer.resolveURL(url)?.let { resolved ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(resolved))) }
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(Temper.colors.pageBg)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(36.dp),
    ) {
        DiscoverSectionHeader(
            "Discover", "Bars worth trying next",
            Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp),
        )

        when {
            state.isLoading && !state.hasAnyContent -> LoadingState()
            !state.hasAnyContent -> EmptyState()
            else -> {
                if (state.topBar != null || state.previousMonthBar != null) {
                    Column(
                        Modifier.padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        state.topBar?.let { top ->
                            TopBarOfMonthCard(
                                top = top,
                                saved = recKey(top.brand, top.name) in state.savedKeys,
                                onToggleSave = { viewModel.toggleWishlist(top.brand, top.name, top.cacao, "") },
                                onShop = { openUrl(AffiliateOffer.forTopBar(top)?.affiliateURL) },
                            )
                        }
                        // The month before, in a smaller secondary card just below.
                        state.previousMonthBar?.let { prev ->
                            PreviousMonthBarCard(
                                top = prev,
                                saved = recKey(prev.brand, prev.name) in state.savedKeys,
                                onToggleSave = { viewModel.toggleWishlist(prev.brand, prev.name, prev.cacao, "") },
                            )
                        }
                    }
                }

                RecommendedSection(state, viewModel, openUrl)

                if (state.flights.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        DiscoverSectionHeader(
                            "Tasting flights", "Curated bar sets, ready to taste",
                            Modifier.padding(horizontal = 20.dp),
                        )
                        Column(
                            Modifier.padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            state.flights.forEach { flight ->
                                FlightSummaryCard(flight) { openUrl(AffiliateOffer.forFlightBundle(flight)?.affiliateURL) }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── Recommended section ──────────────────────────────────────────────────────

@Composable
private fun RecommendedSection(
    state: DiscoverUiState,
    viewModel: DiscoverViewModel,
    openUrl: (String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        DiscoverSectionHeader(
            "Picked for you", "Curated from your taste profile",
            Modifier.padding(horizontal = 20.dp),
        )
        when {
            state.isColdStart -> ColdStartCard(Modifier.padding(horizontal = 20.dp))
            state.groups.isEmpty() -> Text(
                "No new bars to recommend right now — check back after more tasters share their ratings.",
                style = Temper.type.caption, color = Temper.colors.earth,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            else -> state.groups.forEach { group ->
                RecommendationGroupView(group, state.savedKeys, viewModel, openUrl)
            }
        }
    }
}

@Composable
private fun RecommendationGroupView(
    group: RecommendationGroup,
    savedKeys: Set<String>,
    viewModel: DiscoverViewModel,
    openUrl: (String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(group.title.uppercase(), style = Temper.type.sectionLabel, color = Temper.colors.green)
            Text(group.subtitle, style = Temper.type.caption, color = Temper.colors.earth)
        }
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            group.bars.forEach { rec ->
                val key = recKey(rec.entry.brand, rec.entry.name)
                RecommendationRow(
                    entry = rec.entry,
                    saved = key in savedKeys,
                    onToggleSave = { viewModel.toggleWishlist(rec.entry.brand, rec.entry.name, rec.entry.cacao, rec.entry.origin) },
                    onShop = { openUrl(AffiliateOffer.forCommunityEntry(rec.entry)?.affiliateURL) },
                    loadStats = { viewModel.loadGlobalStats(it) },
                )
            }
        }
    }
}

/**
 * One recommended bar. Tapping the row expands it to reveal the bar's GLOBAL
 * (community-aggregate) score from `bar_stats`, fetched lazily on first expand
 * via [loadStats]. The per-bar rating number and the "because you love…" reason
 * pill are intentionally gone — the group header already states the reason.
 */
@Composable
private fun RecommendationRow(
    entry: DBCommunityEntry,
    saved: Boolean,
    onToggleSave: () -> Unit,
    onShop: () -> Unit,
    loadStats: suspend (DBCommunityEntry) -> BarStats?,
) {
    var expanded by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf<BarStats?>(null) }
    var loading by remember { mutableStateOf(false) }

    // Fetch the global score once, the first time the row is expanded.
    LaunchedEffect(expanded) {
        if (expanded && stats == null && !loading) {
            loading = true
            stats = loadStats(entry)
            loading = false
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Tapping the header row toggles the expanded global-score panel; the save
        // button's own clickable consumes its taps so it doesn't also toggle.
        Row(
            Modifier.fillMaxWidth().noRippleClickable { expanded = !expanded },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BarPlaceholderTile(
                entry.brand, entry.name, entry.cacao, entry.photo_url,
                modifier = Modifier.size(88.dp).clip(RoundedCornerShape(12.dp)),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(entry.brand.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.orange, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (entry.cacao > 0) InlineTagSmall("${entry.cacao}%")
                    if (entry.origin.isNotEmpty()) InlineTagSmall(entry.origin)
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null,
                    tint = Temper.colors.earth.copy(alpha = 0.6f), modifier = Modifier.size(20.dp),
                )
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (saved) Temper.colors.green else Temper.colors.orange)
                        .noRippleClickable(onToggleSave),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (saved) Icons.Filled.Check else Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (expanded) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Temper.colors.border))
            GlobalScorePanel(stats, loading)
        }
        if (!entry.affiliate_url.isNullOrEmpty()) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Temper.colors.border))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                ShopChip(onShop)
            }
        }
    }
}

/** Expanded panel: the bar's GLOBAL community-aggregate score + per-axis breakdown
 *  (from `bar_stats`). The axis breakdown self-hides when no logs carry detailed
 *  scores; the overall score + rating count always show. Mirrors iOS `globalScoreSection`. */
@Composable
private fun GlobalScorePanel(stats: BarStats?, loading: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            loading && stats == null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(color = Temper.colors.green, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Text("Loading community scores…", fontSize = 12.sp, color = Temper.colors.earth)
            }
            stats != null -> {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("GLOBAL SCORE", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.green)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${stats.times_logged} ${if (stats.times_logged == 1) "rating" else "ratings"}",
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth,
                    )
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stats.avg_rating?.let { formatRating(it) } ?: "—", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange)
                    Text("/ 10", fontSize = 13.sp, color = Temper.colors.earth)
                }
                ScoreBreakdownView(stats.avg_look, stats.avg_aroma, stats.avg_flavor, stats.avg_texture, stats.avg_finish)
            }
            else -> Text("No community scores yet.", fontSize = 12.sp, color = Temper.colors.earth)
        }
    }
}

@Composable
private fun ShopChip(onShop: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(Temper.colors.orange)
            .noRippleClickable(onShop)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Icon(Icons.Filled.ShoppingBag, null, tint = Color.White, modifier = Modifier.size(10.dp))
        Text("Shop", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun ColdStartCard(modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(16.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Filled.AutoAwesome, null, tint = Temper.colors.green.copy(alpha = 0.6f), modifier = Modifier.size(32.dp))
        Text("Log a few bars to get personalized picks", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown, textAlign = TextAlign.Center)
        Text(
            "We use your ratings, favorite origins and cacao % to find bars you'll love.",
            fontSize = 12.sp, color = Temper.colors.earth, textAlign = TextAlign.Center,
        )
    }
}

// ── Top Bar of the Month ─────────────────────────────────────────────────────

@Composable
private fun TopBarOfMonthCard(
    top: TopBarOfMonth,
    saved: Boolean,
    onToggleSave: () -> Unit,
    onShop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cream = Color(0xFFF5EDD8)
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.orange.copy(alpha = 0.4f), RoundedCornerShape(22.dp)),
    ) {
        // Hero band — solid gradient, no individual photo.
        Box(
            Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF2D4A35), Color(0xFF0A1A0F)))),
        ) {
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.25f))
                    .border(1.2.dp, Temper.colors.orange, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Star, null, tint = Temper.colors.orange, modifier = Modifier.size(11.dp))
                Text(monthBadge(top.month_start), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Temper.colors.orange)
            }
            Column(
                Modifier.align(Alignment.Center).padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(top.brand.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, color = Temper.colors.orange, textAlign = TextAlign.Center)
                Text(top.name, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, fontSize = 28.sp, color = cream, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (top.cacao > 0) {
                    Text("${top.cacao}% CACAO", fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.4.sp, color = cream.copy(alpha = 0.75f))
                }
            }
        }
        // Info band.
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(top.brand.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = Temper.colors.orange)
                    Text(top.name, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = Temper.colors.brown, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                Column(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Temper.colors.orange.copy(alpha = 0.08f))
                        .border(1.dp, Temper.colors.orange.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(formatRating(top.avg_rating), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange)
                    Text("COMMUNITY", fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, color = Temper.colors.earth)
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, Temper.colors.border, RoundedCornerShape(12.dp))
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatCell("${top.post_count}", if (top.post_count == 1) "RATING" else "RATINGS", Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(28.dp).background(Temper.colors.border))
                StatCell("${top.cacao}%", "CACAO", Modifier.weight(1f))
            }
            // Save to wishlist.
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (saved) Temper.colors.orange.copy(alpha = 0.12f) else Temper.colors.orange)
                    .then(if (saved) Modifier.border(1.2.dp, Temper.colors.orange, RoundedCornerShape(14.dp)) else Modifier)
                    .noRippleClickable(onToggleSave),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, null, tint = if (saved) Temper.colors.orange else Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (saved) "Saved to wishlist" else "Save to wishlist", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (saved) Temper.colors.orange else Color.White)
            }
            if (top.hasAffiliateLink) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Temper.colors.green)
                        .noRippleClickable(onShop),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.ShoppingBag, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Shop this bar", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
    }
}

/**
 * Compact companion to [TopBarOfMonthCard] showing the month-before's winner.
 * Like the hero it surfaces only bar-level aggregates (no individual rater's
 * photo) — a gradient + star tile stands in for imagery. Mirrors iOS
 * `PreviousMonthBarCard`.
 */
@Composable
private fun PreviousMonthBarCard(
    top: TopBarOfMonth,
    saved: Boolean,
    onToggleSave: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF2D4A35), Color(0xFF0A1A0F)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Star, null, tint = Temper.colors.orange, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(prevMonthEyebrow(top.month_start), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.orange, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(top.name, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Temper.colors.brown, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(top.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (top.cacao > 0) Text("${top.cacao}%", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(Icons.Filled.Star, null, tint = Temper.colors.orange, modifier = Modifier.size(10.dp))
                    Text(formatRating(top.avg_rating), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange)
                }
                Text("${top.post_count} ${if (top.post_count == 1) "rating" else "ratings"}", fontSize = 11.sp, color = Temper.colors.earth)
            }
        }
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (saved) Temper.colors.orange.copy(alpha = 0.12f) else Temper.colors.orange)
                .then(if (saved) Modifier.border(1.2.dp, Temper.colors.orange, CircleShape) else Modifier)
                .noRippleClickable(onToggleSave),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, null, tint = if (saved) Temper.colors.orange else Color.White, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown, maxLines = 1)
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, color = Temper.colors.earth)
    }
}

// ── Tasting flight card ──────────────────────────────────────────────────────

@Composable
private fun FlightSummaryCard(flight: TastingFlight, onShop: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(18.dp)),
    ) {
        // Top strip: curated hero, else a mosaic of placeholder tiles.
        val hero = flight.hero_image_url
        if (!hero.isNullOrEmpty()) {
            AsyncImage(model = hero, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(140.dp))
        } else {
            Row(Modifier.fillMaxWidth().height(140.dp)) {
                flight.items.take(4).forEach { item ->
                    BarPlaceholderTile(item.brand, item.name, item.cacao ?: 0, item.image_url, compact = true, modifier = Modifier.weight(1f).fillMaxSize())
                }
                if (flight.items.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxSize().background(Temper.colors.lightBg))
                }
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    flight.inferredKind.label,
                    fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.orange,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Temper.colors.orange.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
                Text(flight.statsDescriptor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth)
            }
            Text(flight.title, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = Temper.colors.brown, maxLines = 2, overflow = TextOverflow.Ellipsis)
            flight.description?.takeIf { it.isNotEmpty() }?.let {
                Text(it, fontSize = 14.sp, color = Temper.colors.earth, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                flight.items.forEachIndexed { i, item ->
                    Text(
                        "${i + 1}.  ${item.brand} — ${item.name}" + (item.cacao?.takeIf { it > 0 }?.let { " · $it%" } ?: ""),
                        fontSize = 13.sp, color = Temper.colors.brown, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (flight.hasAnyShopOption) {
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(Temper.colors.border))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Temper.colors.green)
                        .noRippleClickable(onShop),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.ShoppingBag, null, tint = Color.White, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(flight.price_label ?: "Shop the flight", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
    }
}

// ── Shared pieces ────────────────────────────────────────────────────────────

@Composable
private fun DiscoverSectionHeader(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(40.dp).height(2.5.dp).background(Temper.colors.orange))
        Text(title, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = Temper.colors.brown)
        Text(subtitle, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 15.sp, color = Temper.colors.earth)
    }
}

/** Text-based "letterpress" thumbnail used in place of an individual rater's photo. */
@Composable
private fun BarPlaceholderTile(
    brand: String,
    name: String,
    cacao: Int,
    imageURL: String?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (!imageURL.isNullOrEmpty()) {
        AsyncImage(model = imageURL, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
        return
    }
    val cream = Color(0xFFF5EDD8)
    Box(modifier.background(Brush.linearGradient(tileColors(brand, name))), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxSize().padding(vertical = if (compact) 10.dp else 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(brand.uppercase(), fontSize = if (compact) 9.sp else 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Temper.colors.orange, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(name, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, fontSize = if (compact) 14.sp else 13.sp, color = cream, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (cacao > 0) {
                Text("$cacao%", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, fontSize = if (compact) 12.sp else 11.sp, color = cream.copy(alpha = 0.85f))
            } else {
                Spacer(Modifier.height(1.dp))
            }
        }
    }
}

@Composable
private fun InlineTagSmall(text: String) {
    Text(
        text,
        fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth, maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Temper.colors.pageBg)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun LoadingState() {
    Column(
        Modifier.fillMaxWidth().padding(top = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(color = Temper.colors.green)
        Text("Finding picks for you…", fontSize = 13.sp, color = Temper.colors.earth)
    }
}

@Composable
private fun EmptyState() {
    Column(
        Modifier.fillMaxWidth().padding(top = 80.dp, start = 40.dp, end = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Icons.Filled.AutoAwesome, null, tint = Temper.colors.green.copy(alpha = 0.4f), modifier = Modifier.size(44.dp))
        Text("More to discover soon", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
        Text(
            "Recommendations, top bars, and curated flights will appear here.",
            fontSize = 13.sp, color = Temper.colors.earth, textAlign = TextAlign.Center,
        )
    }
}

// ── Helpers ──────────────────────────────────────────────────────────────────

private fun recKey(brand: String, name: String): String =
    com.dianahilton.temper.data.discover.Recommender.key(brand, name)

private fun formatRating(value: Double): String = String.format(Locale.US, "%.1f", value)

/** Deterministic chocolate-toned gradient per bar (mirrors iOS `tintColors`). */
private fun tileColors(brand: String, name: String): List<Color> {
    val palette = listOf(
        listOf(Color(0xFF3D2817), Color(0xFF1C1108)),
        listOf(Color(0xFF2D4A35), Color(0xFF0A1A0F)),
        listOf(Color(0xFF3D2520), Color(0xFF1C0F0A)),
        listOf(Color(0xFF1C2A18), Color(0xFF0A1206)),
        listOf(Color(0xFF4A2E1A), Color(0xFF1F1208)),
    )
    val hash = kotlin.math.abs(brand.hashCode() xor name.hashCode())
    return palette[hash % palette.size]
}

private fun monthBadge(monthStart: String?): String {
    val month = monthStart?.let {
        runCatching { LocalDate.parse(it).format(DateTimeFormatter.ofPattern("MMMM", Locale.US)).uppercase() }.getOrNull()
    }
    return if (month.isNullOrEmpty()) "BAR OF THE MONTH" else "BAR OF THE MONTH · $month"
}

/** Eyebrow for the compact previous-month card: the aggregated month, or "PREVIOUSLY". */
private fun prevMonthEyebrow(monthStart: String?): String {
    val month = monthStart?.let {
        runCatching { LocalDate.parse(it).format(DateTimeFormatter.ofPattern("MMMM", Locale.US)).uppercase() }.getOrNull()
    }
    return if (month.isNullOrEmpty()) "PREVIOUSLY" else "BAR OF THE MONTH · $month"
}

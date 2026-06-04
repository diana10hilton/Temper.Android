package com.dianahilton.temper.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.ui.components.FilterButton
import com.dianahilton.temper.ui.components.FilterContext
import com.dianahilton.temper.ui.components.FilterSheet
import com.dianahilton.temper.ui.components.FilterState
import com.dianahilton.temper.ui.components.thumbGradient
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable
import java.util.Locale

/**
 * The Community tab, ported from iOS `CommunityFeedView`: an All/Following toggle,
 * debounced search, and a vertical feed of [CommunityCard]s. Tapping a card opens
 * the community-bar detail (or the editable personal detail for one's own post).
 *
 * Deferred (per plan): per-card like/comment actions, the notifications bell +
 * filter sheet in the header, profile navigation, and pagination.
 */
@Composable
fun CommunityScreen(
    onOpenEntry: (DBCommunityEntry) -> Unit,
    onOpenOwnBar: (DBCommunityEntry) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CommunityViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val filterState = remember { FilterState() }
    var showFilters by remember { mutableStateOf(false) }
    val availableBrands = remember(state.entries) { state.entries.map { it.brand }.filter { it.isNotEmpty() }.distinct().sorted() }
    val availableOrigins = remember(state.entries) { state.entries.map { it.origin }.filter { it.isNotEmpty() }.distinct().sorted() }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Temper.colors.pageBg)) {
            Column(Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Community", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Temper.colors.brown)
                    Text(
                        if (state.followingOnly) "Ratings from people you follow" else "Ratings shared by all tasters",
                        fontSize = 13.sp, color = Temper.colors.earth,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TogglePill("All Users", active = !state.followingOnly) { viewModel.setFollowingOnly(false) }
                    TogglePill("Following", active = state.followingOnly) { viewModel.setFollowingOnly(true) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1f)) { SearchField(state.search, onChange = viewModel::setSearch) }
                    FilterButton(filterState.isActive, { showFilters = true })
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Temper.colors.border))

            when {
                state.isLoading && state.entries.isEmpty() -> CenteredLoader()
                state.entries.isEmpty() -> CommunityEmpty(state, onRetry = viewModel::retry)
                else -> LazyColumn(
                    contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 100.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.entries, key = { it.id }) { entry ->
                        CommunityCard(
                            entry = entry,
                            isOwnPost = viewModel.isOwnPost(entry),
                            saved = recKey(entry.brand, entry.name) in state.savedKeys,
                            onTapCard = { if (viewModel.isOwnPost(entry)) onOpenOwnBar(entry) else onOpenEntry(entry) },
                            onToggleSave = { viewModel.toggleWishlist(entry) },
                        )
                    }
                }
            }
        }
        if (showFilters) {
            FilterSheet(
                state = filterState,
                context = FilterContext.COMMUNITY,
                availableBrands = availableBrands,
                availableOrigins = availableOrigins,
                onDismiss = {
                    showFilters = false
                    viewModel.applyFilters(
                        types = filterState.selectedTypes.map { it.raw },
                        brands = filterState.selectedBrands.toList(),
                        origins = filterState.selectedOrigins.toList(),
                        cacaoMin = filterState.cacaoMin,
                        cacaoMax = filterState.cacaoMax,
                        ratingMin = filterState.ratingMin,
                        ratingMax = filterState.ratingMax,
                        dateFrom = filterState.dateTriedFrom,
                        dateTo = filterState.dateTriedTo,
                    )
                },
            )
        }
    }
}

@Composable
private fun TogglePill(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        color = if (active) Color.White else Temper.colors.earth,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) Temper.colors.green else Temper.colors.card)
            .noRippleClickable(onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Filled.Search, null, tint = Temper.colors.earth, modifier = Modifier.size(16.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text("Search bars, brands, or users", fontSize = 15.sp, color = Temper.colors.earth.copy(alpha = 0.6f))
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp, color = Temper.colors.brown),
                cursorBrush = SolidColor(Temper.colors.green),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                Icons.Filled.Close, "Clear", tint = Temper.colors.earth.copy(alpha = 0.5f),
                modifier = Modifier.size(16.dp).noRippleClickable { onChange("") },
            )
        }
    }
}

@Composable
private fun CommunityCard(
    entry: DBCommunityEntry,
    isOwnPost: Boolean,
    saved: Boolean,
    onTapCard: () -> Unit,
    onToggleSave: () -> Unit,
) {
    val type = ChocolateType.fromRaw(entry.chocolate_type)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(16.dp)),
    ) {
        // Photo hero — tap opens detail.
        Box(
            Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(type.thumbGradient())
                .noRippleClickable(onTapCard),
        ) {
            entry.photo_url?.takeIf { it.isNotEmpty() }?.let {
                AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(entry.brand.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(entry.name, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    formatRating(entry.rating),
                    fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(Temper.colors.green, Temper.colors.greenDark)))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        // Meta row.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(Temper.colors.earth), contentAlignment = Alignment.Center) {
                if (!entry.user_avatar.isNullOrEmpty()) {
                    AsyncImage(model = entry.user_avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(initialsFor(entry.user_name, entry.username), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            entry.user_name?.let { Text(it, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth, maxLines = 1) }
            Spacer(Modifier.weight(1f))
            if (isOwnPost) {
                Text(
                    "Your post", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Temper.colors.green.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 4.dp),
                )
            } else {
                Icon(
                    if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    contentDescription = if (saved) "Saved" else "Save to wishlist",
                    tint = if (saved) Temper.colors.orange else Temper.colors.earth,
                    modifier = Modifier.size(22.dp).noRippleClickable(onToggleSave),
                )
            }
        }
    }
}

// ── States ───────────────────────────────────────────────────────────────────

@Composable
private fun CenteredLoader() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Temper.colors.green)
    }
}

@Composable
private fun CommunityEmpty(state: CommunityUiState, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Public, null, tint = Temper.colors.green.copy(alpha = 0.3f), modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        if (state.error) {
            Text("Couldn't load the feed", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
            Spacer(Modifier.height(4.dp))
            Text("Check your connection and try again.", fontSize = 13.sp, color = Temper.colors.earth, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("Retry", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green, modifier = Modifier.noRippleClickable(onRetry))
        } else {
            Text(
                if (state.followingOnly) "No posts from people you follow" else "No public ratings yet",
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (state.followingOnly) "Follow users to see their public bars here." else "Mark a bar as public when logging to appear here.",
                fontSize = 13.sp, color = Temper.colors.earth, textAlign = TextAlign.Center,
            )
        }
    }
}

private fun recKey(brand: String, name: String): String =
    com.dianahilton.temper.data.discover.Recommender.key(brand, name)

private fun formatRating(value: Double): String = String.format(Locale.US, "%.1f", value)

private fun initialsFor(name: String?, username: String?): String {
    val base = name?.takeIf { it.isNotBlank() } ?: username?.takeIf { it.isNotBlank() } ?: return "?"
    val parts = base.trim().split(" ").filter { it.isNotEmpty() }
    return when {
        parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
        else -> parts.first().take(2).uppercase()
    }
}

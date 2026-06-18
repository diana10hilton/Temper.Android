package com.dianahilton.temper.ui.moderation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dianahilton.temper.data.discover.Recommender
import com.dianahilton.temper.data.model.DBBarAffiliate
import com.dianahilton.temper.data.model.StandardizedBar
import com.dianahilton.temper.data.model.StandardizedBarSort
import com.dianahilton.temper.data.repo.AffiliateRepository
import com.dianahilton.temper.data.repo.DiscoverRepository
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.TemperTextField
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.absorbPointerInput
import com.dianahilton.temper.ui.theme.noRippleClickable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.URI
import java.util.Locale

/** Client-side link-status filter for the standardized-bar browser. */
enum class LinkFilter(val label: String) { ALL("All links"), NEEDS("Needs link"), HAS("Has link") }

data class AffiliateAdminUiState(
    // Linked tab.
    val isLoading: Boolean = true,
    val affiliates: List<DBBarAffiliate> = emptyList(),
    val error: Boolean = false,
    // All-bars browser.
    val standardized: List<StandardizedBar> = emptyList(),
    val isLoadingBars: Boolean = false,
    val search: String = "",
    val sort: StandardizedBarSort = StandardizedBarSort.REVIEWS,
    val minReviews: Int = 1,
    val minRating: Double = 0.0,
    val linkFilter: LinkFilter = LinkFilter.ALL,
)

/**
 * Backs the moderator affiliate manager, ported from iOS `BarAffiliateManagementView`.
 * Holds both the curated affiliate list (the "Linked" tab) and the standardized-catalog
 * browser (the "All bars" tab) with text search (debounced), sort, and min-review /
 * min-rating filters. The link-status filter is applied client-side against the loaded
 * affiliate rows.
 */
class AffiliateAdminViewModel : ViewModel() {
    private val _state = MutableStateFlow(AffiliateAdminUiState())
    val state: StateFlow<AffiliateAdminUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    init { load(); loadStandardized() }

    /** Reload the curated affiliate list (the "Linked" tab). */
    fun load() {
        _state.value = _state.value.copy(isLoading = true, error = false)
        viewModelScope.launch {
            runCatching { AffiliateRepository.fetchBarAffiliates() }
                .onSuccess { _state.value = _state.value.copy(isLoading = false, affiliates = it, error = false) }
                .onFailure { _state.value = _state.value.copy(isLoading = false, error = true) }
        }
    }

    /** Reload the standardized-catalog browser with the current filters. */
    fun loadStandardized() {
        _state.value = _state.value.copy(isLoadingBars = true)
        viewModelScope.launch {
            val s = _state.value
            runCatching {
                DiscoverRepository.fetchStandardizedBars(
                    search = s.search, minReviews = s.minReviews, minRating = s.minRating, sort = s.sort,
                )
            }
                .onSuccess { _state.value = _state.value.copy(isLoadingBars = false, standardized = it) }
                .onFailure { _state.value = _state.value.copy(isLoadingBars = false, standardized = emptyList()) }
        }
    }

    fun setSearch(q: String) {
        _state.value = _state.value.copy(search = q)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(300) // debounce keystrokes
            loadStandardized()
        }
    }

    fun setSort(v: StandardizedBarSort) { _state.value = _state.value.copy(sort = v); loadStandardized() }
    fun setMinReviews(v: Int) { _state.value = _state.value.copy(minReviews = v); loadStandardized() }
    fun setMinRating(v: Double) { _state.value = _state.value.copy(minRating = v); loadStandardized() }
    fun setLinkFilter(v: LinkFilter) { _state.value = _state.value.copy(linkFilter = v) }

    /** Whether the loaded affiliate catalog already has a link for [bar]'s identity. */
    fun linkExists(bar: StandardizedBar): Boolean {
        val nb = Recommender.dbNorm(bar.brand)
        val nn = Recommender.dbNorm(bar.name)
        return _state.value.affiliates.any { it.norm_brand == nb && it.norm_name == nn && it.cacao == bar.cacao }
    }

    fun delete(id: String) {
        viewModelScope.launch { runCatching { AffiliateRepository.deleteBarAffiliate(id) }.also { load() } }
    }
}

private sealed interface AffiliateEdit {
    data object New : AffiliateEdit
    data class Edit(val entry: DBBarAffiliate) : AffiliateEdit
    data class Prefill(val bar: StandardizedBar) : AffiliateEdit
}

/** Moderator dashboard for bar affiliate links: browse the standardized catalog, plus
 *  list / add / edit / delete curated links. */
@Composable
fun BarAffiliateManagementScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AffiliateAdminViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    var editor by remember { mutableStateOf<AffiliateEdit?>(null) }
    var deleteCandidate by remember { mutableStateOf<DBBarAffiliate?>(null) }
    var segment by remember { mutableStateOf(0) } // 0 = All bars, 1 = Linked

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg)) {
        GreenTopBar("Bar Affiliates", onBack = onBack, trailing = {
            Icon(Icons.Filled.Add, "New affiliate", tint = Color.White, modifier = Modifier.size(24.dp).noRippleClickable { editor = AffiliateEdit.New })
        })

        SegmentToggle(segment) { segment = it }

        if (segment == 0) {
            AllBarsTab(state, viewModel) { editor = AffiliateEdit.Prefill(it) }
        } else {
            LinkedTab(state, onEdit = { editor = AffiliateEdit.Edit(it) }, onDelete = { deleteCandidate = it })
        }
    }

    editor?.let { target ->
        BackHandler(enabled = true) { editor = null }
        AddBarAffiliateScreen(
            editing = (target as? AffiliateEdit.Edit)?.entry,
            prefill = (target as? AffiliateEdit.Prefill)?.bar,
            onClose = { editor = null },
            onSaved = { editor = null; viewModel.load(); viewModel.loadStandardized() },
            modifier = Modifier.absorbPointerInput(),
        )
    }

    deleteCandidate?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete affiliate link?") },
            text = { Text("${entry.brand} ${entry.name} will no longer show a Shop button on Discover.") },
            confirmButton = { TextButton(onClick = { viewModel.delete(entry.id); deleteCandidate = null }) { Text("Delete", color = Temper.colors.danger) } },
            dismissButton = { TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") } },
        )
    }
}

// ── Segmented control ─────────────────────────────────────────────────────────

@Composable
private fun SegmentToggle(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        SegmentTab("All bars", selected == 0, Modifier.weight(1f)) { onSelect(0) }
        SegmentTab("Linked", selected == 1, Modifier.weight(1f)) { onSelect(1) }
    }
}

@Composable
private fun SegmentTab(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        color = if (active) Color.White else Temper.colors.earth,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) Temper.colors.green else Color.Transparent)
            .noRippleClickable(onClick)
            .padding(vertical = 8.dp),
    )
}

// ── All-bars browser ────────────────────────────────────────────────────────

@Composable
private fun AllBarsTab(
    state: AffiliateAdminUiState,
    viewModel: AffiliateAdminViewModel,
    onPick: (StandardizedBar) -> Unit,
) {
    val visible = when (state.linkFilter) {
        LinkFilter.ALL -> state.standardized
        LinkFilter.NEEDS -> state.standardized.filterNot { viewModel.linkExists(it) }
        LinkFilter.HAS -> state.standardized.filter { viewModel.linkExists(it) }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 20.dp)) {
            TemperTextField("Search standardized bars", state.search, { viewModel.setSearch(it) })
        }
        Spacer(Modifier.height(8.dp))
        FilterBar(state, viewModel)
        when {
            state.isLoadingBars && state.standardized.isEmpty() ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Temper.colors.green) }
            visible.isEmpty() -> Column(
                Modifier.fillMaxSize().padding(40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Filled.Search, null, tint = Temper.colors.green.copy(alpha = 0.4f), modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    if (state.search.isEmpty() && state.standardized.isEmpty()) "No standardized bars yet" else "No bars match these filters",
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown, textAlign = TextAlign.Center,
                )
            }
            else -> LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(visible, key = { it.id }) { bar ->
                    StandardizedBarRow(bar, hasLink = viewModel.linkExists(bar)) { onPick(bar) }
                }
            }
        }
    }
}

@Composable
private fun FilterBar(state: AffiliateAdminUiState, viewModel: AffiliateAdminViewModel) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Sort
        FilterChipMenu(label = state.sort.label, active = false) { dismiss ->
            StandardizedBarSort.entries.forEach { opt ->
                DropdownMenuItem(text = { Text(opt.label) }, onClick = { viewModel.setSort(opt); dismiss() })
            }
        }
        // Min reviews
        FilterChipMenu(
            label = if (state.minReviews > 1) "${state.minReviews}+ reviews" else "Reviews",
            active = state.minReviews > 1,
        ) { dismiss ->
            listOf(1 to "Any reviews", 2 to "2+ reviews", 3 to "3+ reviews", 5 to "5+ reviews", 10 to "10+ reviews").forEach { (v, t) ->
                DropdownMenuItem(text = { Text(t) }, onClick = { viewModel.setMinReviews(v); dismiss() })
            }
        }
        // Min rating
        FilterChipMenu(
            label = if (state.minRating > 0) "${state.minRating.toInt()}+ rating" else "Rating",
            active = state.minRating > 0,
        ) { dismiss ->
            listOf(0.0 to "Any rating", 7.0 to "7+ rating", 8.0 to "8+ rating", 9.0 to "9+ rating").forEach { (v, t) ->
                DropdownMenuItem(text = { Text(t) }, onClick = { viewModel.setMinRating(v); dismiss() })
            }
        }
        // Link status
        FilterChipMenu(label = state.linkFilter.label, active = state.linkFilter != LinkFilter.ALL) { dismiss ->
            LinkFilter.entries.forEach { opt ->
                DropdownMenuItem(text = { Text(opt.label) }, onClick = { viewModel.setLinkFilter(opt); dismiss() })
            }
        }
    }
}

@Composable
private fun FilterChipMenu(label: String, active: Boolean, menu: @Composable (dismiss: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .clip(CircleShape)
                .background(if (active) Temper.colors.green else Temper.colors.card)
                .border(1.dp, if (active) Color.Transparent else Temper.colors.border, CircleShape)
                .noRippleClickable { open = true }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (active) Color.White else Temper.colors.earth)
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = if (active) Color.White else Temper.colors.earth, modifier = Modifier.size(14.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            menu { open = false }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StandardizedBarRow(bar: StandardizedBar, hasLink: Boolean, onTap: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(12.dp))
            .noRippleClickable(onTap)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (bar.brand.isNotEmpty()) Text(bar.brand.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.orange, maxLines = 1)
                Text(bar.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown, maxLines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (bar.cacao > 0) Text("${bar.cacao}%", fontSize = 12.sp, color = Temper.colors.earth)
                    bar.origin?.takeIf { it.isNotEmpty() }?.let { Text(it, fontSize = 12.sp, color = Temper.colors.earth) }
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(Icons.Filled.Star, null, tint = Temper.colors.orange, modifier = Modifier.size(9.dp))
                    Text(bar.avg_rating?.let { String.format(Locale.US, "%.1f", it) } ?: "—", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange)
                }
                Text("${bar.times_logged} ${if (bar.times_logged == 1) "review" else "reviews"}", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth)
                LinkBadge(hasLink)
            }
        }
        if (bar.hasDetailedScores) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AxisPill("Look", bar.avg_look)
                AxisPill("Aroma", bar.avg_aroma)
                AxisPill("Flavor", bar.avg_flavor)
                AxisPill("Texture", bar.avg_texture)
                AxisPill("Finish", bar.avg_finish)
            }
        }
    }
}

@Composable
private fun AxisPill(label: String, value: Double?) {
    if (value == null) return
    Row(
        Modifier
            .clip(CircleShape)
            .background(Temper.colors.pageBg)
            .border(0.5.dp, Temper.colors.border, CircleShape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(label, fontSize = 10.sp, color = Temper.colors.earth)
        Text(String.format(Locale.US, "%.1f", value), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown)
    }
}

@Composable
private fun LinkBadge(hasLink: Boolean) {
    val tint = if (hasLink) Temper.colors.green else Temper.colors.earth
    Row(
        Modifier.clip(CircleShape).background(tint.copy(alpha = 0.1f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(if (hasLink) Icons.Filled.Link else Icons.Filled.Add, null, tint = tint, modifier = Modifier.size(9.dp))
        Text(if (hasLink) "Link set" else "Add link", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tint)
    }
}

// ── Linked tab (curated affiliate list) ───────────────────────────────────────

@Composable
private fun LinkedTab(state: AffiliateAdminUiState, onEdit: (DBBarAffiliate) -> Unit, onDelete: (DBBarAffiliate) -> Unit) {
    when {
        state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Temper.colors.green) }
        state.affiliates.isEmpty() -> Empty(state.error)
        else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.affiliates, key = { it.id }) { entry ->
                AffiliateRow(entry, onEdit = { onEdit(entry) }, onDelete = { onDelete(entry) })
            }
        }
    }
}

@Composable
private fun AffiliateRow(entry: DBBarAffiliate, onEdit: () -> Unit, onDelete: () -> Unit) {
    val host = runCatching { URI(entry.affiliate_url).host }.getOrNull()?.takeIf { it.isNotEmpty() } ?: entry.affiliate_url
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(14.dp)).noRippleClickable(onEdit).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (entry.brand.isNotEmpty()) Text(entry.brand.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Temper.colors.orange)
                Text(entry.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (entry.cacao > 0) Text("${entry.cacao}%", fontSize = 12.sp, color = Temper.colors.earth)
                    entry.origin?.takeIf { it.isNotEmpty() }?.let { Text(it, fontSize = 12.sp, color = Temper.colors.earth) }
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (entry.avg_rating > 0) String.format(Locale.US, "%.1f", entry.avg_rating) else "—", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Temper.colors.green)
                Text(if (entry.post_count == 1) "1 RATING" else "${entry.post_count} RATINGS", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth.copy(alpha = 0.7f))
            }
            Icon(Icons.Filled.Close, "Delete", tint = Temper.colors.earth.copy(alpha = 0.5f), modifier = Modifier.size(20.dp).noRippleClickable(onDelete))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.Link, null, tint = Temper.colors.green, modifier = Modifier.size(13.dp))
            Text(host, fontSize = 12.sp, color = Temper.colors.green, maxLines = 1)
            entry.discount_code?.takeIf { it.isNotEmpty() }?.let {
                Text(it, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Temper.colors.orange.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun Empty(error: Boolean) {
    Column(Modifier.fillMaxSize().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Filled.Link, null, tint = Temper.colors.green.copy(alpha = 0.3f), modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        Text(if (error) "Couldn't load affiliates" else "No affiliate links yet", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
        if (!error) {
            Spacer(Modifier.height(4.dp))
            Text("Add one with the + button, or from the All bars tab.", fontSize = 13.sp, color = Temper.colors.earth, textAlign = TextAlign.Center)
        }
    }
}

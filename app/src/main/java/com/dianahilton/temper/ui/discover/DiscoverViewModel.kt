package com.dianahilton.temper.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.discover.Recommender
import com.dianahilton.temper.data.model.BarAliasRow
import com.dianahilton.temper.data.model.BarStats
import com.dianahilton.temper.data.model.CanonicalBar
import com.dianahilton.temper.data.model.CanonicalMaps
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.data.model.RecommendationGroup
import com.dianahilton.temper.data.model.TastingFlight
import com.dianahilton.temper.data.model.TopBarOfMonth
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.data.repo.BarRepository
import com.dianahilton.temper.data.repo.BarSaveService
import com.dianahilton.temper.data.repo.DiscoverRepository
import com.dianahilton.temper.data.repo.FeedRepository
import com.dianahilton.temper.data.repo.WishlistRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/** Everything the Discover tab renders, mirroring iOS `DiscoverView`'s three
 *  sections (top bar of the month, picked-for-you, tasting flights). */
data class DiscoverUiState(
    val isLoading: Boolean = true,
    val topBar: TopBarOfMonth? = null,
    /** The month-before's winner, shown in a smaller card below the hero (months_ago=2). */
    val previousMonthBar: TopBarOfMonth? = null,
    val flights: List<TastingFlight> = emptyList(),
    val groups: List<RecommendationGroup> = emptyList(),
    val isColdStart: Boolean = false,
    /** [Recommender.key]s of bars already on the user's wishlist (drives the save toggle). */
    val savedKeys: Set<String> = emptySet(),
) {
    val hasAnyContent: Boolean
        get() = groups.isNotEmpty() || isColdStart || topBar != null ||
            previousMonthBar != null || flights.isNotEmpty()
}

/**
 * Backs the Discover tab. Loads the monthly top bar, curated flights, and computes
 * personalized recommendation groups via [Recommender] over the community feed,
 * the user's own bars, and the canonical-bar catalog — exactly the inputs iOS
 * `DiscoverView` feeds `Recommender.groupedRecommendations`. The wishlist is loaded
 * too so the "save" affordances reflect current state and can toggle optimistically.
 */
class DiscoverViewModel : ViewModel() {
    private val _state = MutableStateFlow(DiscoverUiState())
    val state: StateFlow<DiscoverUiState> = _state.asStateFlow()

    private var wishlist: List<WishlistItem> = emptyList()
    /** Canonical-bar catalog from the last [load]; reused to resolve a recommended
     *  bar's identity before fetching its global score (see [loadGlobalStats]). */
    private var maps: CanonicalMaps = CanonicalMaps()

    init { load() }

    fun load() {
        val userId = AuthRepository.currentUserId() ?: run {
            _state.value = _state.value.copy(isLoading = false)
            return
        }
        _state.value = _state.value.copy(isLoading = true)
        viewModelScope.launch {
            runCatching {
                coroutineScope {
                    val topD = async { runCatching { DiscoverRepository.fetchTopBarOfMonth(monthsAgo = 1) }.getOrNull() }
                    val prevD = async { runCatching { DiscoverRepository.fetchTopBarOfMonth(monthsAgo = 2) }.getOrNull() }
                    val flightsD = async { runCatching { DiscoverRepository.fetchTastingFlights() }.getOrDefault(emptyList()) }
                    val candidatesD = async { runCatching { FeedRepository.fetchRecommendableCommunityBars() }.getOrDefault(emptyList()) }
                    val aliasesD = async { runCatching { DiscoverRepository.fetchBarAliases() }.getOrDefault(emptyList()) }
                    val barsD = async { runCatching { BarRepository.fetchBars(userId) }.getOrDefault(emptyList()) }
                    val wishD = async { runCatching { WishlistRepository.fetchWishlist(userId) }.getOrDefault(emptyList()) }

                    val userBars = barsD.await()
                    maps = foldCanonical(aliasesD.await())
                    wishlist = wishD.await()
                    val groups = Recommender.groupedRecommendations(
                        candidates = candidatesD.await(),
                        userBars = userBars,
                        wishlist = wishlist,
                        maps = maps,
                    )
                    DiscoverUiState(
                        isLoading = false,
                        topBar = topD.await(),
                        previousMonthBar = prevD.await(),
                        flights = flightsD.await(),
                        groups = groups,
                        isColdStart = userBars.size < Recommender.minBarsForPersonalization,
                        savedKeys = wishlist.map { Recommender.key(it.brand, it.name) }.toSet(),
                    )
                }
            }.onSuccess { _state.value = it }
                .onFailure { _state.value = _state.value.copy(isLoading = false) }
        }
    }

    /**
     * Toggle a bar on/off the wishlist from a Discover card, optimistically updating
     * [DiscoverUiState.savedKeys]. Mirrors iOS `RecommendationRow.toggleWishlist` /
     * `TopBarOfTheMonthCard.toggleWishlist`: bar-level facts only (no rater's tags,
     * notes, or photo).
     */
    fun toggleWishlist(brand: String, name: String, cacao: Int, origin: String) {
        val userId = AuthRepository.currentUserId() ?: return
        val key = Recommender.key(brand, name)
        val existing = wishlist.firstOrNull { Recommender.key(it.brand, it.name) == key }
        if (existing != null) {
            wishlist = wishlist.filterNot { it.id == existing.id }
            _state.value = _state.value.copy(savedKeys = _state.value.savedKeys - key)
            viewModelScope.launch {
                runCatching { BarSaveService.removeWishlist(existing, userId) }.onFailure { load() }
            }
        } else {
            val item = WishlistItem(
                id = UUID.randomUUID().toString(),
                brand = brand, name = name, cacao = cacao, origin = origin,
                region = "", type = ChocolateType.DARK,
            )
            wishlist = wishlist + item
            _state.value = _state.value.copy(savedKeys = _state.value.savedKeys + key)
            viewModelScope.launch {
                runCatching { BarSaveService.addWishlist(item, null, userId) }
                    .onSuccess { saved -> wishlist = wishlist.map { if (it.id == item.id) saved else it } }
                    .onFailure {
                        wishlist = wishlist.filterNot { it.id == item.id }
                        _state.value = _state.value.copy(savedKeys = _state.value.savedKeys - key)
                    }
            }
        }
    }

    /**
     * Global community-aggregate score for one recommended bar, fetched lazily from
     * the `bar_stats` view when its row is expanded. Resolves the raw identity to
     * its canonical bar (via the loaded [maps]) then to the view's `lower(btrim(...))`
     * key form. Mirrors iOS `RecommendationRow.loadStats`.
     */
    suspend fun loadGlobalStats(entry: DBCommunityEntry): BarStats? {
        val canon = Recommender.canonicalBar(entry.brand, entry.name, entry.cacao, maps)
        return runCatching {
            DiscoverRepository.fetchBarStats(
                canonBrand = canon.brand.trim().lowercase(),
                canonName = canon.name.trim().lowercase(),
                cacao = canon.cacao,
            )
        }.getOrNull()
    }

    /** Fold approved `bar_aliases` rows into the lookup maps the [Recommender] uses
     *  (keys are `normBrand|normName|cacao`, matching `Recommender.canonicalBar`). */
    private fun foldCanonical(rows: List<BarAliasRow>): CanonicalMaps {
        val bars = HashMap<String, CanonicalBar>(rows.size)
        val brands = HashMap<String, String>(rows.size)
        rows.forEach { r ->
            bars["${r.norm_brand}|${r.norm_name}|${r.cacao}"] =
                CanonicalBar(r.canonical_brand, r.canonical_name, r.canonical_cacao)
            brands[r.norm_brand] = r.canonical_brand
        }
        return CanonicalMaps(bars, brands)
    }
}

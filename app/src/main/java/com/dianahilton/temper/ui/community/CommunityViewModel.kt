package com.dianahilton.temper.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.discover.Recommender
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.data.repo.BarSaveService
import com.dianahilton.temper.data.repo.FeedQuery
import com.dianahilton.temper.data.repo.FeedRepository
import com.dianahilton.temper.data.repo.SocialRepository
import com.dianahilton.temper.data.repo.WishlistRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class CommunityUiState(
    val isLoading: Boolean = true,
    val entries: List<DBCommunityEntry> = emptyList(),
    val followingOnly: Boolean = false,
    val search: String = "",
    val error: Boolean = false,
    val savedKeys: Set<String> = emptySet(),
    val currentUserId: String? = null,
)

/**
 * Backs the Community tab, ported from the data side of iOS `CommunityFeedView`.
 * Loads the public feed via [FeedRepository.fetchCommunityFeed] with an All/Following
 * toggle (Following passes the user's follow ids as `followingOnly`) and a 300 ms
 * debounced search. The wishlist is loaded so the per-card bookmark reflects state.
 *
 * Deferred (per plan): like/comment counts + actions, the filter sheet, and cursor
 * pagination (this loads the first page).
 */
class CommunityViewModel : ViewModel() {
    private val _state = MutableStateFlow(CommunityUiState())
    val state: StateFlow<CommunityUiState> = _state.asStateFlow()

    private var followingIds: List<String>? = null
    private var wishlist: List<WishlistItem> = emptyList()
    private var searchJob: Job? = null

    // Server-side filter selections (applied to the FeedQuery on Apply).
    private var filterTypes: List<String> = emptyList()
    private var filterBrands: List<String> = emptyList()
    private var filterOrigins: List<String> = emptyList()
    private var filterCacaoMin = 0
    private var filterCacaoMax = 100
    private var filterRatingMin = 0.0
    private var filterRatingMax = 10.0
    private var filterDateFrom = ""
    private var filterDateTo = ""

    init { load() }

    fun load() {
        viewModelScope.launch {
            val uid = AuthRepository.currentUserId()
            _state.value = _state.value.copy(currentUserId = uid)
            if (uid != null) {
                if (followingIds == null) {
                    followingIds = runCatching { SocialRepository.fetchFollowing(uid).map { it.followingId } }
                        .getOrDefault(emptyList())
                }
                wishlist = runCatching { WishlistRepository.fetchWishlist(uid) }.getOrDefault(emptyList())
            }
            refreshFeed()
        }
    }

    private suspend fun refreshFeed() {
        val s = _state.value
        _state.value = s.copy(isLoading = true)
        val query = FeedQuery(
            search = s.search.trim(),
            types = filterTypes,
            brands = filterBrands,
            origins = filterOrigins,
            cacaoMin = filterCacaoMin,
            cacaoMax = filterCacaoMax,
            ratingMin = filterRatingMin,
            ratingMax = filterRatingMax,
            dateFrom = filterDateFrom,
            dateTo = filterDateTo,
            followingOnly = if (s.followingOnly) (followingIds ?: emptyList()) else null,
        )
        runCatching { FeedRepository.fetchCommunityFeed(query) }
            .onSuccess { entries ->
                _state.value = _state.value.copy(
                    isLoading = false, entries = entries, error = false,
                    savedKeys = wishlist.map { Recommender.key(it.brand, it.name) }.toSet(),
                )
            }
            .onFailure { _state.value = _state.value.copy(isLoading = false, error = true) }
    }

    fun setFollowingOnly(value: Boolean) {
        if (_state.value.followingOnly == value) return
        _state.value = _state.value.copy(followingOnly = value)
        viewModelScope.launch { refreshFeed() }
    }

    fun setSearch(value: String) {
        _state.value = _state.value.copy(search = value)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(300)
            refreshFeed()
        }
    }

    fun retry() {
        viewModelScope.launch { refreshFeed() }
    }

    /** Apply filter selections to the server-side feed query and reload. */
    fun applyFilters(
        types: List<String>,
        brands: List<String>,
        origins: List<String>,
        cacaoMin: Int,
        cacaoMax: Int,
        ratingMin: Double,
        ratingMax: Double,
        dateFrom: String,
        dateTo: String,
    ) {
        filterTypes = types; filterBrands = brands; filterOrigins = origins
        filterCacaoMin = cacaoMin; filterCacaoMax = cacaoMax
        filterRatingMin = ratingMin; filterRatingMax = ratingMax
        filterDateFrom = dateFrom; filterDateTo = dateTo
        viewModelScope.launch { refreshFeed() }
    }

    fun isOwnPost(entry: DBCommunityEntry): Boolean =
        _state.value.currentUserId?.equals(entry.user_id, ignoreCase = true) == true

    /** Toggle a feed bar on/off the wishlist (bar-level facts only), optimistically. */
    fun toggleWishlist(entry: DBCommunityEntry) {
        val userId = AuthRepository.currentUserId() ?: return
        val key = Recommender.key(entry.brand, entry.name)
        val existing = wishlist.firstOrNull { Recommender.key(it.brand, it.name) == key }
        if (existing != null) {
            wishlist = wishlist.filterNot { it.id == existing.id }
            _state.value = _state.value.copy(savedKeys = _state.value.savedKeys - key)
            viewModelScope.launch { runCatching { BarSaveService.removeWishlist(existing, userId) } }
        } else {
            val item = WishlistItem(
                id = UUID.randomUUID().toString(),
                brand = entry.brand, name = entry.name, cacao = entry.cacao,
                origin = entry.origin, region = entry.region, type = ChocolateType.DARK,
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

    /** Build a [ChocolateBar] from one's own community post so it can open the
     *  personal (editable) detail, mirroring iOS's feed fallback construction. */
    fun ownBar(entry: DBCommunityEntry): ChocolateBar = ChocolateBar(
        id = entry.id, remoteId = entry.id,
        brand = entry.brand, name = entry.name, rating = entry.rating, cacao = entry.cacao,
        origin = entry.origin, region = entry.region,
        inclusions = entry.inclusions.orEmpty(), makerOrigin = entry.maker_origin.orEmpty(),
        type = ChocolateType.fromRaw(entry.chocolate_type),
        tags = entry.tags.orEmpty(), notes = entry.notes.orEmpty(),
        date = entry.date_tried.orEmpty(),
        photoURL = entry.photo_url, photoURLs = entry.photo_urls.orEmpty(),
        isPublic = true, createdAt = entry.created_at,
        scoreLook = entry.score_look, scoreAroma = entry.score_aroma, scoreFlavor = entry.score_flavor,
        scoreTexture = entry.score_texture, scoreFinish = entry.score_finish,
    )
}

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
import com.dianahilton.temper.data.repo.InteractionsRepository
import com.dianahilton.temper.data.repo.SocialRepository
import com.dianahilton.temper.data.repo.WishlistRepository
import kotlinx.coroutines.CancellationException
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
    // Bar ids the current user has liked (lower-cased; drives the filled heart).
    val likedBarIds: Set<String> = emptySet(),
    // Per-bar like / comment counts, keyed by the entry id, loaded lazily on detail open.
    val likeCounts: Map<String, Int> = emptyMap(),
    val commentCounts: Map<String, Int> = emptyMap(),
)

/**
 * Backs the Community tab, ported from the data side of iOS `CommunityFeedView`.
 * Loads the public feed via [FeedRepository.fetchCommunityFeed] with an All/Following
 * toggle (Following passes the user's follow ids as `followingOnly`) and a 300 ms
 * debounced search. The wishlist is loaded so the per-card bookmark reflects state.
 * Likes/comments are owned here too: the liked-bar set loads up front (filled hearts),
 * per-bar counts load lazily when a detail opens, and [toggleLike] is optimistic.
 *
 * Deferred (per plan): cursor pagination (this loads the first page).
 */
class CommunityViewModel : ViewModel() {
    private val _state = MutableStateFlow(CommunityUiState())
    val state: StateFlow<CommunityUiState> = _state.asStateFlow()

    private var followingIds: List<String>? = null
    private var wishlist: List<WishlistItem> = emptyList()
    private var searchJob: Job? = null
    // One debounce/cancel slot per bar, so rapid like-toggles settle before hitting
    // the API (mirrors iOS `likeTasks`). Keyed by the lower-cased bar id.
    private val likeTasks = mutableMapOf<String, Job>()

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
                // Best-effort: a like-state failure must not block the feed. iOS loads
                // the liked-bar set up front so hearts render filled without waiting.
                val liked = runCatching { InteractionsRepository.fetchLikedBarIds(uid) }
                    .getOrDefault(emptySet()).map { it.lowercase() }.toSet()
                _state.value = _state.value.copy(likedBarIds = liked)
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

    /**
     * Toggle a like, optimistically, with a 300 ms debounce so rapid taps settle
     * before a single network write — ported from iOS `DataManager.toggleLike`. Counts
     * are clamped at 0; duplicate/conflict errors from racing toggles are swallowed,
     * and any other failure reverts both the heart and the count.
     */
    fun toggleLike(barId: String) {
        val userId = _state.value.currentUserId ?: return
        val key = barId.lowercase()
        likeTasks[key]?.cancel()

        val wasLiked = key in _state.value.likedBarIds
        run {
            val s = _state.value
            val newLiked = if (wasLiked) s.likedBarIds - key else s.likedBarIds + key
            val cur = s.likeCounts[barId] ?: if (wasLiked) 1 else 0
            val newCount = (if (wasLiked) cur - 1 else cur + 1).coerceAtLeast(0)
            _state.value = s.copy(likedBarIds = newLiked, likeCounts = s.likeCounts + (barId to newCount))
        }

        likeTasks[key] = viewModelScope.launch {
            delay(300)
            try {
                if (wasLiked) InteractionsRepository.unlikePost(userId, barId)
                else InteractionsRepository.likePost(userId, barId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message?.lowercase().orEmpty()
                val benign = "duplicate" in msg || "already exists" in msg || "conflict" in msg
                if (!benign) {
                    // Revert to the pre-toggle state (clamped), matching iOS.
                    val cur = _state.value
                    val revLiked = if (wasLiked) cur.likedBarIds + key else cur.likedBarIds - key
                    val c = cur.likeCounts[barId] ?: if (wasLiked) 0 else 1
                    val revCount = (if (wasLiked) c + 1 else c - 1).coerceAtLeast(0)
                    _state.value = cur.copy(likedBarIds = revLiked, likeCounts = cur.likeCounts + (barId to revCount))
                }
            }
            likeTasks.remove(key)
        }
    }

    /**
     * Lazily load the like + comment counts for a bar when its detail opens, mirroring
     * iOS `CommunityBarDetailView.task`: the like count is fetched only if not already
     * known, the comment count is always refreshed. Both are best-effort.
     */
    fun ensureCountsLoaded(barId: String) {
        viewModelScope.launch {
            if (_state.value.likeCounts[barId] == null) {
                runCatching { InteractionsRepository.fetchLikes(barId).size }.onSuccess {
                    _state.value = _state.value.copy(likeCounts = _state.value.likeCounts + (barId to it))
                }
            }
            runCatching { InteractionsRepository.fetchCommentCount(barId) }.onSuccess {
                _state.value = _state.value.copy(commentCounts = _state.value.commentCounts + (barId to it))
            }
        }
    }

    /** Sync the per-bar comment count after the Comments sheet adds/removes one. */
    fun setCommentCount(barId: String, count: Int) {
        _state.value = _state.value.copy(commentCounts = _state.value.commentCounts + (barId to count))
    }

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

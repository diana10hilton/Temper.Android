package com.dianahilton.temper.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.UserProfile
import com.dianahilton.temper.data.offline.OfflineQueue
import com.dianahilton.temper.data.repo.BarRepository
import com.dianahilton.temper.data.repo.BarSaveService
import com.dianahilton.temper.data.repo.ProfileRepository
import com.dianahilton.temper.data.repo.SocialRepository
import com.dianahilton.temper.data.repo.WishlistRepository
import com.dianahilton.temper.data.util.BarStatsCalculator
import com.dianahilton.temper.ui.addbar.AddBarResult
import com.dianahilton.temper.data.util.BrandCount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** The derived profile-header stats, computed once per load from the user's bars. */
data class HomeStats(
    val favCacao: Int?,
    val favOrigin: String?,
    val sinceLastTasting: String,
    val mostTriedBrand: BrandCount?,
    val topRatedBrand: String?,
    val topNotes: List<String>,
    val topBars: List<ChocolateBar>,
    // Chart sections (Timeline / Score Distribution / Origins).
    val timelineByYear: Map<String, Int> = emptyMap(),
    val sortedYears: List<String> = emptyList(),
    val maxYearCount: Int = 1,
    val monthCountsByYear: Map<String, Map<String, Int>> = emptyMap(),
    val scoreDistribution: Map<Int, Int> = emptyMap(),
    val uniqueOrigins: List<String> = emptyList(),
) {
    companion object {
        val EMPTY = HomeStats(
            favCacao = null,
            favOrigin = null,
            sinceLastTasting = "—",
            mostTriedBrand = null,
            topRatedBrand = null,
            topNotes = emptyList(),
            topBars = emptyList(),
        )
    }
}

/** Everything the My Bars (Profile) home tab renders. */
data class HomeUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val profile: UserProfile = UserProfile.EMPTY,
    val bars: List<ChocolateBar> = emptyList(),
    val wishlistCount: Int = 0,
    val followingCount: Int = 0,
    val followerCount: Int = 0,
    val stats: HomeStats = HomeStats.EMPTY,
)

/**
 * Backs the home tab, mirroring the parts of iOS `DataManager` the home views read:
 * it loads the profile, bars, wishlist count, and social counts, merges the auth
 * email into the profile (the repo leaves it blank, like iOS `fetchProfile`), and
 * derives the header stats via [BarStatsCalculator].
 *
 * Profile/bars/wishlist load in parallel and are all required; the social counts
 * are best-effort (wrapped so a failure leaves them at 0 rather than blanking the
 * whole screen), exactly as iOS loads following/followers as fire-and-forget.
 */
class HomeViewModel : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        load()
        // When the offline queue drains queued writes, reload so the UI picks up the
        // server-confirmed bars (remoteIds, photo URLs). drop(1) skips the seed emission.
        viewModelScope.launch { OfflineQueue.lastSyncAt.drop(1).collect { load() } }
    }

    fun load() {
        val userId = AuthRepository.currentUserId()
        if (userId == null) {
            _state.value = _state.value.copy(isLoading = false, error = "You're not signed in.")
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            val result = runCatching {
                coroutineScope {
                    val profileDeferred = async { ProfileRepository.fetchProfile(userId) }
                    val barsDeferred = async { BarRepository.fetchBars(userId) }
                    val wishlistDeferred = async { WishlistRepository.fetchWishlist(userId) }
                    // Best-effort: a social-count failure must not fail the load.
                    val followingDeferred = async {
                        runCatching { SocialRepository.fetchFollowing(userId).size }.getOrDefault(0)
                    }
                    val followersDeferred = async {
                        runCatching { SocialRepository.fetchFollowers(userId).size }.getOrDefault(0)
                    }

                    val email = AuthRepository.currentUserEmail()
                    val profile = profileDeferred.await().copy(email = email)
                    // Merge in any bars still queued offline (not on the server yet) so they
                    // survive a reload / cold restart; server rows win on id collisions.
                    val bars = (barsDeferred.await() + OfflineQueue.pendingBars(userId)).distinctBy { it.id }

                    HomeUiState(
                        isLoading = false,
                        error = null,
                        profile = profile,
                        bars = bars,
                        wishlistCount = (wishlistDeferred.await() + OfflineQueue.pendingWishlistItems(userId))
                            .distinctBy { it.id }.size,
                        followingCount = followingDeferred.await(),
                        followerCount = followersDeferred.await(),
                        stats = computeStats(bars),
                    )
                }
            }
            _state.value = result.getOrElse { error ->
                _state.value.copy(isLoading = false, error = friendlyError(error))
            }
        }
    }

    fun retry() = load()

    /**
     * Delete a bar, mirroring iOS `DataManager.deleteBar`: drop it locally and
     * recompute the header stats immediately (optimistic), then delete remotely via the
     * offline-aware [BarSaveService] (which queues the delete on a network error and drops
     * any pending op for an unsynced bar). Only a hard error reloads to reconcile.
     */
    fun deleteBar(bar: ChocolateBar) {
        val userId = AuthRepository.currentUserId() ?: return
        val remaining = _state.value.bars.filterNot { it.id == bar.id }
        _state.value = _state.value.copy(bars = remaining, stats = computeStats(remaining))
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { BarSaveService.deleteBar(bar, userId) }.onFailure { load() }
        }
    }

    /**
     * Persist the Add/Edit screen's output, mirroring iOS `DataManager.addBar/
     * updateBar/addToWishlist/...`: apply the change to local state optimistically
     * (so the UI updates the instant the sheet dismisses), then run the network
     * save on [viewModelScope] — which outlives the screen — via [BarSaveService].
     * On success we fold in the server-confirmed bar (now carrying its remoteId /
     * photo URLs); on failure we reconcile by reloading from the backend.
     */
    fun persist(result: AddBarResult) {
        val userId = AuthRepository.currentUserId() ?: return
        when (result) {
            is AddBarResult.TriedNew -> {
                upsertBar(result.bar)
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { BarSaveService.addBar(result.bar, result.main, result.extras, userId, ::upsertBar) }
                        .onSuccess { upsertBar(it) }
                        .onFailure { load() }
                }
            }
            is AddBarResult.TriedEdit -> {
                upsertBar(result.bar)
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        BarSaveService.updateBar(result.bar, result.previous, result.main, result.newExtras, userId, ::upsertBar)
                    }.onSuccess { upsertBar(it) }.onFailure { load() }
                }
            }
            is AddBarResult.Promote -> {
                upsertBar(result.bar)
                adjustWishlistCount(-1)
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        val saved = BarSaveService.addBar(result.bar, result.main, result.extras, userId, ::upsertBar)
                        upsertBar(saved)
                        BarSaveService.removeWishlist(result.wishlist, userId)
                    }.onFailure { load() }
                }
            }
            is AddBarResult.WishlistNew -> {
                adjustWishlistCount(1)
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { BarSaveService.addWishlist(result.item, result.main, userId) }
                        .onFailure { load() }
                }
            }
            is AddBarResult.WishlistEdit -> {
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { BarSaveService.updateWishlist(result.item, result.previous, result.main, userId) }
                }
            }
        }
    }

    /** Insert-or-replace a bar by id and recompute the header stats (optimistic). */
    private fun upsertBar(bar: ChocolateBar) {
        val current = _state.value.bars
        val idx = current.indexOfFirst { it.id == bar.id }
        val updated = if (idx >= 0) current.toMutableList().also { it[idx] = bar } else listOf(bar) + current
        _state.value = _state.value.copy(bars = updated, stats = computeStats(updated))
    }

    /** Optimistically nudge the wishlist count (e.g. a delete from the wishlist
     *  screen) so the profile header stays in sync without a full reload. */
    fun adjustWishlistCount(delta: Int) {
        _state.value = _state.value.copy(
            wishlistCount = (_state.value.wishlistCount + delta).coerceAtLeast(0),
        )
    }

    private fun computeStats(bars: List<ChocolateBar>): HomeStats {
        val timeline = BarStatsCalculator.timelineByYear(bars)
        val years = timeline.keys.sorted()
        return HomeStats(
            favCacao = BarStatsCalculator.favCacao(bars),
            favOrigin = BarStatsCalculator.favOrigin(bars),
            sinceLastTasting = BarStatsCalculator.formatTimeSinceLastTasting(
                BarStatsCalculator.daysSinceLastTasting(bars),
            ),
            mostTriedBrand = BarStatsCalculator.mostTriedBrand(bars),
            topRatedBrand = BarStatsCalculator.topRatedBrand(bars),
            topNotes = BarStatsCalculator.topTastingNotes(bars),
            topBars = BarStatsCalculator.topBars(bars),
            timelineByYear = timeline,
            sortedYears = years,
            maxYearCount = maxOf(timeline.values.maxOrNull() ?: 1, 1),
            monthCountsByYear = years.associateWith { BarStatsCalculator.monthCounts(bars, it) },
            scoreDistribution = BarStatsCalculator.scoreDistribution(bars),
            uniqueOrigins = BarStatsCalculator.uniqueOrigins(bars),
        )
    }

    /** Map a load failure to one short, friendly line — same idea as iOS
     *  `friendlyError`, matching on the lower-cased message. */
    private fun friendlyError(error: Throwable): String {
        val msg = error.message?.lowercase().orEmpty()
        return when {
            "network" in msg || "host" in msg || "timeout" in msg || "connect" in msg ->
                "Couldn't reach the server. Check your connection and try again."
            else -> "Something went wrong loading your bars. Tap to retry."
        }
    }
}

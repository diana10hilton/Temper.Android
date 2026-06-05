package com.dianahilton.temper.data.offline

import android.content.Context
import android.content.SharedPreferences
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.data.repo.BarRepository
import com.dianahilton.temper.data.repo.PhotoRepository
import com.dianahilton.temper.data.repo.ProfileRepository
import com.dianahilton.temper.data.repo.WishlistRepository
import com.dianahilton.temper.data.util.PhotoCache
import com.dianahilton.temper.data.util.isCancellation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The offline write queue, ported from the pending-operations machinery in iOS
 * `DataManager`. Writes that fail with a network error are [enqueue]d as
 * [PendingOperation]s (persisted as JSON in SharedPreferences) and replayed by [drain]
 * when connectivity returns — preserving optimistic offline edits instead of dropping
 * them on the next refresh.
 *
 * Faithful to iOS, with two deliberate adaptations to the Android architecture:
 *  - There's no central in-memory `bars`/`wishlist` store here (that lives in the
 *    ViewModels), so a successful drain bumps [lastSyncAt] and the VMs reload, rather
 *    than the drain surgically patching an array.
 *  - No text read-cache (`writeCache`) — the project scopes this to the *write* queue +
 *    photo cache; reads still come from the server.
 *
 * Process-wide singleton; [init] is idempotent and called from `MainActivity.onCreate`.
 */
object OfflineQueue {
    private const val PREFS = "temper_offline"
    private const val KEY_PENDING = "t_pending_ops"
    // Surfaced as "stuck" after this many failed attempts; dropped entirely past the drop
    // threshold so a poison-pill op can't block the sync badge forever (iOS thresholds).
    private const val STUCK_FAILURE_THRESHOLD = 3
    private const val STUCK_DROP_THRESHOLD = 8

    private lateinit var prefs: SharedPreferences
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _pendingCount = MutableStateFlow(0)
    /** Number of queued ops — drives a "syncing" badge. */
    val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()

    private val _stuckCount = MutableStateFlow(0)
    /** Ops that have failed `STUCK_FAILURE_THRESHOLD`+ times (offer a manual clear). */
    val stuckCount: StateFlow<Int> = _stuckCount.asStateFlow()

    private val _cloudError = MutableStateFlow<String?>(null)
    /** Transient banner text, e.g. "Saved offline — will sync when connected". */
    val cloudError: StateFlow<String?> = _cloudError.asStateFlow()

    private val _lastSyncAt = MutableStateFlow(0L)
    /** Bumps when a drain syncs ≥1 op; ViewModels observe it to reload from the server. */
    val lastSyncAt: StateFlow<Long> = _lastSyncAt.asStateFlow()

    @Volatile private var isSyncing = false
    @Volatile private var drainCancelled = false

    fun init(context: Context) {
        if (this::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ops = loadOps()
        _pendingCount.value = ops.size
        _stuckCount.value = ops.count { it.failureCount >= STUCK_FAILURE_THRESHOLD }
    }

    // ── Banner ────────────────────────────────────────────────────────────────
    fun reportSavedOffline() { _cloudError.value = "Saved offline — will sync when connected" }
    fun clearCloudError() { _cloudError.value = null }

    // ── Persistence ─────────────────────────────────────────────────────────────
    private fun loadOps(): List<PendingOperation> {
        // Graceful if a read (e.g. a VM's pendingBars merge) races ahead of init.
        if (!this::prefs.isInitialized) return emptyList()
        val raw = prefs.getString(KEY_PENDING, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<PendingOperation>>(raw) }.getOrDefault(emptyList())
    }

    private fun saveOps(ops: List<PendingOperation>) {
        prefs.edit().putString(KEY_PENDING, json.encodeToString(ops)).apply()
        _pendingCount.value = ops.size
        _stuckCount.value = ops.count { it.failureCount >= STUCK_FAILURE_THRESHOLD }
    }

    // ── Enqueue (last-write-wins dedup, iOS `enqueuePendingOp`) ──────────────────
    @Synchronized
    fun enqueue(op: PendingOperation) {
        val ops = loadOps().toMutableList()
        val barId = op.bar?.id
        val wishId = op.wishlistItem?.id
        when {
            barId != null -> {
                // Clean up any locally-saved extras the replaced op owned (else they leak).
                ops.filter { it.bar?.id == barId && it.userId == op.userId }
                    .forEach { stale -> stale.additionalPhotoFileNames?.forEach(PhotoCache::deletePhotoLocally) }
                ops.removeAll { it.bar?.id == barId && it.userId == op.userId }
            }
            wishId != null -> ops.removeAll { it.wishlistItem?.id == wishId && it.userId == op.userId }
            else -> when (op.type) {
                // Profile/markPasswordSet have no per-row id — collapse to one per user.
                OpType.updateProfile, OpType.markPasswordSet ->
                    ops.removeAll { it.type == op.type && it.userId == op.userId }
                else -> Unit
            }
        }
        ops.add(op)
        saveOps(ops)
    }

    fun enqueueMarkPasswordSet(userId: String) {
        enqueue(PendingOperation(type = OpType.markPasswordSet, userId = userId))
    }

    /** Bars carried by queued add/update ops for [userId], so a list load can show
     *  offline-created tastings (which aren't on the server yet) and they survive a cold
     *  restart. The caller dedups against server rows by `id`. */
    fun pendingBars(userId: String): List<ChocolateBar> =
        loadOps().filter { it.userId == userId && (it.type == OpType.addBar || it.type == OpType.updateBar) }
            .mapNotNull { it.bar }

    /** Wishlist counterpart to [pendingBars]. */
    fun pendingWishlistItems(userId: String): List<WishlistItem> =
        loadOps().filter { it.userId == userId && (it.type == OpType.addWishlist || it.type == OpType.updateWishlist) }
            .mapNotNull { it.wishlistItem }

    /**
     * Fold an edit of an offline-created (not-yet-synced) bar into its pending `.addBar`
     * op so the eventual insert uses the edited data — ported from iOS
     * `foldEditIntoPendingAdd`. Carries forward not-yet-uploaded extras (invisible to the
     * edit UI) and appends the new ones, rewriting the queue directly so the dedup path
     * doesn't delete the files the rebuilt op still references.
     */
    @Synchronized
    fun foldEditIntoPendingAdd(bar: ChocolateBar, previous: ChocolateBar, newExtras: List<String>, userId: String) {
        val ops = loadOps().toMutableList()
        val carried = ops.firstOrNull { it.bar?.id == bar.id }?.additionalPhotoFileNames ?: emptyList()
        val combined = carried + newExtras
        ops.removeAll { it.bar?.id == bar.id }
        ops.add(PendingOperation(type = OpType.addBar, bar = bar, userId = userId,
            additionalPhotoFileNames = combined.ifEmpty { null }))
        saveOps(ops)
        if (previous.photoFileName != null && previous.photoFileName != bar.photoFileName) {
            PhotoCache.deletePhotoLocally(previous.photoFileName)
        }
    }

    /** Drop every queued op for a bar (cleaning up its local extras) — called when a bar
     *  is deleted so an unsynced `.addBar` doesn't resurrect it (iOS `removePendingBarOps`). */
    @Synchronized
    fun removePendingBarOps(barId: String) {
        val ops = loadOps()
        if (ops.none { it.bar?.id == barId }) return
        ops.filter { it.bar?.id == barId }
            .forEach { stale -> stale.additionalPhotoFileNames?.forEach(PhotoCache::deletePhotoLocally) }
        saveOps(ops.filterNot { it.bar?.id == barId })
    }

    @Synchronized
    fun removePendingWishlistOps(itemId: String) {
        val ops = loadOps()
        if (ops.none { it.wishlistItem?.id == itemId }) return
        saveOps(ops.filterNot { it.wishlistItem?.id == itemId })
    }

    /** User-facing reset from Settings — drop every queued op + its local extras. Touches
     *  no cloud rows (iOS `clearStuckPendingOps`). */
    @Synchronized
    fun clearStuckPendingOps() {
        loadOps().forEach { op -> op.additionalPhotoFileNames?.forEach(PhotoCache::deletePhotoLocally) }
        saveOps(emptyList())
    }

    // ── Drain progress helpers (mutate the persisted queue so retries are idempotent) ──
    @Synchronized
    private fun promoteAddOpToUpdate(opId: String, rid: String, photoURL: String?, photoURLs: List<String>) {
        val ops = loadOps().toMutableList()
        val i = ops.indexOfFirst { it.id == opId }.takeIf { it >= 0 } ?: return
        val o = ops[i]
        ops[i] = o.copy(type = OpType.updateBar, bar = o.bar?.copy(
            remoteId = rid, photoURL = photoURL ?: o.bar.photoURL, photoURLs = photoURLs))
        saveOps(ops)
    }

    @Synchronized
    private fun promoteAddWishlistToUpdate(opId: String, rid: String, photoURL: String?) {
        val ops = loadOps().toMutableList()
        val i = ops.indexOfFirst { it.id == opId }.takeIf { it >= 0 } ?: return
        val o = ops[i]
        ops[i] = o.copy(type = OpType.updateWishlist, wishlistItem = o.wishlistItem?.copy(
            remoteId = rid, photoURL = photoURL ?: o.wishlistItem.photoURL))
        saveOps(ops)
    }

    @Synchronized
    private fun recordDrainExtraProgress(opId: String, uploadedURL: String, uploadedFilename: String) {
        val ops = loadOps().toMutableList()
        val i = ops.indexOfFirst { it.id == opId }.takeIf { it >= 0 } ?: return
        val o = ops[i]
        ops[i] = o.copy(
            bar = o.bar?.copy(photoURLs = o.bar.photoURLs + uploadedURL),
            additionalPhotoFileNames = o.additionalPhotoFileNames?.filterNot { it == uploadedFilename },
        )
        saveOps(ops)
    }

    /** Bump an op's failure counter; drop it (and its local files) past the drop
     *  threshold. Returns true if dropped (iOS `bumpFailureCount`). */
    @Synchronized
    private fun bumpFailureCount(opId: String): Boolean {
        val ops = loadOps().toMutableList()
        val i = ops.indexOfFirst { it.id == opId }.takeIf { it >= 0 } ?: return false
        val bumped = ops[i].copy(failureCount = ops[i].failureCount + 1)
        return if (bumped.failureCount > STUCK_DROP_THRESHOLD) {
            bumped.additionalPhotoFileNames?.forEach(PhotoCache::deletePhotoLocally)
            ops.removeAt(i)
            saveOps(ops)
            true
        } else {
            ops[i] = bumped
            saveOps(ops)
            false
        }
    }

    // ── Drain ────────────────────────────────────────────────────────────────────
    /** Retry queued writes if signed-in, online, and non-empty. Safe to call repeatedly —
     *  [drain] guards against concurrent runs (iOS `retryPendingSyncIfNeeded`). */
    fun retryPendingSyncIfNeeded() {
        if (AuthRepository.currentUserId() == null) return
        if (!NetworkMonitor.isConnected.value) return
        if (_pendingCount.value == 0) return
        scope.launch { drain() }
    }

    /** Stop the in-flight drain (e.g. on sign-out) so it doesn't write to a stale account. */
    fun cancelActiveDrain() { drainCancelled = true }

    /** Drop the ops we processed this pass, re-reading first so a concurrent [enqueue]
     *  isn't lost (the synchronized analogue of iOS's main-actor atomic merge). */
    @Synchronized
    private fun removeCompleted(succeeded: Set<String>) {
        if (succeeded.isEmpty()) return
        saveOps(loadOps().filterNot { it.id in succeeded })
    }

    private suspend fun drain() {
        if (isSyncing) return
        isSyncing = true
        drainCancelled = false
        val cachedUserId = AuthRepository.currentUserId()
        val succeeded = mutableSetOf<String>()
        val localFilesToCleanup = mutableListOf<String>()
        var anySynced = false
        try {
            for (op in loadOps()) {
                if (drainCancelled) break
                // Skip (and discard) ops from a different account than the active session.
                if (op.userId != cachedUserId) { succeeded.add(op.id); continue }
                try {
                    replay(op, cachedUserId!!, localFilesToCleanup)
                    succeeded.add(op.id)
                    anySynced = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (!isCancellation(e)) bumpFailureCount(op.id)
                }
            }
            // Atomic merge: reload (may include newly enqueued ops) and drop only the ones
            // we processed, then clean up the local files we successfully uploaded.
            removeCompleted(succeeded)
            localFilesToCleanup.forEach(PhotoCache::deletePhotoLocally)
            if (anySynced) _lastSyncAt.value = System.currentTimeMillis()
        } finally {
            isSyncing = false
        }
    }

    /** Replay one op against the cloud, uploading any locally-cached photos and recording
     *  per-step progress so a mid-op failure doesn't duplicate work on the next attempt. */
    private suspend fun replay(op: PendingOperation, userId: String, cleanup: MutableList<String>) {
        when (op.type) {
            OpType.addBar -> op.bar?.let { opBar ->
                var bar = opBar
                val rid = bar.remoteId ?: run {
                    val newRid = BarRepository.insertBar(bar, userId)
                    bar = bar.copy(remoteId = newRid)
                    // Promote to updateBar BEFORE any upload that could throw, so a retry
                    // doesn't re-insert a duplicate row.
                    promoteAddOpToUpdate(op.id, newRid, bar.photoURL, bar.photoURLs)
                    newRid
                }
                if (bar.photoURL == null && bar.photoFileName != null) {
                    PhotoCache.loadPhoto(bar.photoFileName)?.let { img ->
                        bar = bar.copy(photoURL = PhotoRepository.uploadPhoto(img, userId, rid))
                    }
                }
                for (name in op.additionalPhotoFileNames.orEmpty()) {
                    val img = PhotoCache.loadPhoto(name) ?: continue
                    val url = PhotoRepository.uploadAdditionalPhoto(img, userId, rid)
                    bar = bar.copy(photoURLs = bar.photoURLs + url)
                    recordDrainExtraProgress(op.id, url, name)
                    cleanup.add(name)
                }
                if (bar.photoURL != null || bar.photoURLs.isNotEmpty()) BarRepository.updateBar(bar)
            }
            OpType.updateBar -> op.bar?.let { opBar ->
                var bar = opBar
                val rid = bar.remoteId
                if (bar.photoURL == null && bar.photoFileName != null && rid != null) {
                    PhotoCache.loadPhoto(bar.photoFileName)?.let { img ->
                        bar = bar.copy(photoURL = PhotoRepository.uploadPhoto(img, userId, rid))
                    }
                }
                if (rid != null) {
                    for (name in op.additionalPhotoFileNames.orEmpty()) {
                        val img = PhotoCache.loadPhoto(name) ?: continue
                        val url = PhotoRepository.uploadAdditionalPhoto(img, userId, rid)
                        bar = bar.copy(photoURLs = bar.photoURLs + url)
                        recordDrainExtraProgress(op.id, url, name)
                        cleanup.add(name)
                    }
                }
                BarRepository.updateBar(bar)
            }
            OpType.deleteBar -> op.bar?.let { bar ->
                bar.remoteId?.let { rid ->
                    BarRepository.deleteBar(rid)
                    if (bar.photoURL != null) PhotoRepository.deletePhoto(userId, rid)
                }
            }
            OpType.addWishlist -> op.wishlistItem?.let { opItem ->
                var item = opItem
                val rid = item.remoteId ?: run {
                    val newRid = WishlistRepository.insertWishlistItem(item, userId)
                    item = item.copy(remoteId = newRid)
                    promoteAddWishlistToUpdate(op.id, newRid, item.photoURL)
                    newRid
                }
                if (item.photoURL == null && item.photoFileName != null) {
                    PhotoCache.loadPhoto(item.photoFileName)?.let { img ->
                        item = item.copy(photoURL = PhotoRepository.uploadPhoto(img, userId, rid))
                        WishlistRepository.updateWishlistItem(item, rid)
                    }
                }
            }
            OpType.updateWishlist -> op.wishlistItem?.let { opItem ->
                val rid = opItem.remoteId ?: return@let
                var item = opItem
                if (item.photoURL == null && item.photoFileName != null) {
                    PhotoCache.loadPhoto(item.photoFileName)?.let { img ->
                        item = item.copy(photoURL = PhotoRepository.uploadPhoto(img, userId, rid))
                    }
                }
                WishlistRepository.updateWishlistItem(item, rid)
            }
            OpType.deleteWishlist -> op.wishlistItem?.remoteId?.let { rid ->
                WishlistRepository.deleteWishlistItem(rid)
            }
            OpType.updateProfile -> ProfileRepository.upsertProfile(
                userId = userId,
                name = op.profileName.orEmpty(),
                bio = op.profileBio.orEmpty(),
                username = op.profileUsername,
                image = null,
                existingAvatarURL = op.profileAvatarUrl,
            )
            OpType.markPasswordSet -> ProfileRepository.markPasswordSet(userId)
        }
    }
}

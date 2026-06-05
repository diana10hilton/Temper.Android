package com.dianahilton.temper.data.repo

import android.graphics.Bitmap
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.data.offline.OfflineQueue
import com.dianahilton.temper.data.offline.OpType
import com.dianahilton.temper.data.offline.PendingOperation
import com.dianahilton.temper.data.util.PhotoCache
import com.dianahilton.temper.data.util.isCancellation
import com.dianahilton.temper.data.util.isNetworkError

/**
 * Composes the row writes ([BarRepository]/[WishlistRepository]) with photo uploads
 * ([PhotoRepository]) into the "save a bar / wishlist item with its photos" operations
 * the Add/Edit screen needs — and makes them **offline-aware**, ported from iOS
 * `DataManager.addBar/updateBar/deleteBar/addToWishlist/updateWishlistItem/removeFromWishlist`.
 *
 * The contract for each write:
 *  - photos are saved to the local [PhotoCache] up front, and [onOptimistic] is invoked
 *    with that local-photo copy so the UI shows it instantly — even offline, before the
 *    (doomed) network attempt;
 *  - on a **network error** the op is enqueued in [OfflineQueue] (as `addBar` or
 *    `updateBar` depending on whether the row was already inserted — so a replay can't
 *    duplicate it), a "saved offline" banner is requested, and the optimistic item is
 *    returned instead of throwing;
 *  - on a **hard error** every artifact we created (local files, orphaned cloud objects)
 *    is cleaned up and the error is rethrown for the caller to revert;
 *  - on **success** the synced item is returned with its cloud URLs and the now-redundant
 *    local files deleted.
 */
object BarSaveService {

    private class ExtraUpload(val name: String, val image: Bitmap)

    /** Insert a new tasting (offline-aware). See the class contract. */
    suspend fun addBar(
        bar: ChocolateBar,
        mainImage: Bitmap?,
        extraImages: List<Bitmap>,
        userId: String,
        onOptimistic: (ChocolateBar) -> Unit = {},
    ): ChocolateBar {
        val mainName = mainImage?.let { PhotoCache.savePhotoLocally(it) }
        val pending = extraImages.mapNotNullTo(mutableListOf()) { img ->
            PhotoCache.savePhotoLocally(img)?.let { ExtraUpload(it, img) }
        }
        var b = bar.copy(photoFileName = mainName ?: bar.photoFileName)
        onOptimistic(b)

        val uploadedURLs = mutableListOf<String>()
        val uploadedLocalNames = mutableListOf<String>()
        try {
            val rid = BarRepository.insertBar(b, userId)
            b = b.copy(remoteId = rid)
            if (mainImage != null) b = b.copy(photoURL = PhotoRepository.uploadPhoto(mainImage, userId, rid))
            // Upload extras one at a time so a mid-loop throw leaves already-uploaded URLs
            // on `b` and the rest as still-pending local files.
            while (pending.isNotEmpty()) {
                val (name, img) = pending.first().let { it.name to it.image }
                val url = PhotoRepository.uploadAdditionalPhoto(img, userId, rid)
                b = b.copy(photoURLs = b.photoURLs + url)
                uploadedURLs.add(url); uploadedLocalNames.add(name)
                pending.removeAt(0)
            }
            if (mainImage != null || uploadedLocalNames.isNotEmpty()) BarRepository.updateBar(b)
            cleanupLocal(mainName, uploadedLocalNames)
            return b.copy(photoFileName = null)
        } catch (e: Throwable) {
            if (isCancellation(e)) throw e
            if (isNetworkError(e)) return enqueueBar(b, pending, userId)
            cleanupHardFailure(mainName, pending, uploadedLocalNames, uploadedURLs)
            throw e
        }
    }

    /** Update an existing tasting (offline-aware). [previous] is the pre-edit bar, used to
     *  detect dropped photos and to fold an edit of a not-yet-synced bar. */
    suspend fun updateBar(
        bar: ChocolateBar,
        previous: ChocolateBar,
        mainImage: Bitmap?,
        newExtraImages: List<Bitmap>,
        userId: String,
        onOptimistic: (ChocolateBar) -> Unit = {},
    ): ChocolateBar {
        val mainName = mainImage?.let { PhotoCache.savePhotoLocally(it) }
        val pending = newExtraImages.mapNotNullTo(mutableListOf()) { img ->
            PhotoCache.savePhotoLocally(img)?.let { ExtraUpload(it, img) }
        }
        var b = bar.copy(photoFileName = mainName ?: bar.photoFileName)
        onOptimistic(b)

        // Offline-created bar with no cloud row yet: fold the edit into its pending
        // `.addBar` op so the eventual insert uses the new data (iOS `foldEditIntoPendingAdd`).
        if (b.remoteId == null) {
            OfflineQueue.foldEditIntoPendingAdd(b, previous, pending.map { it.name }, userId)
            return b
        }

        val rid = b.remoteId!!
        val uploadedURLs = mutableListOf<String>()
        val uploadedLocalNames = mutableListOf<String>()
        try {
            if (mainImage != null) b = b.copy(photoURL = PhotoRepository.uploadPhoto(mainImage, userId, rid))
            while (pending.isNotEmpty()) {
                val (name, img) = pending.first().let { it.name to it.image }
                val url = PhotoRepository.uploadAdditionalPhoto(img, userId, rid)
                b = b.copy(photoURLs = b.photoURLs + url)
                uploadedURLs.add(url); uploadedLocalNames.add(name)
                pending.removeAt(0)
            }
            BarRepository.updateBar(b)
            // Hero cleared (had one, now none) → remove the canonical object.
            if (previous.photoURL != null && b.photoURL == null) runCatching { PhotoRepository.deletePhoto(userId, rid) }
            // Extras the user removed during the edit → delete their storage objects.
            val removed = previous.photoURLs.filterNot { it in b.photoURLs.toSet() }
            if (removed.isNotEmpty()) runCatching { PhotoRepository.deletePhotoURLs(removed) }
            cleanupLocal(mainName, uploadedLocalNames)
            return b.copy(photoFileName = null)
        } catch (e: Throwable) {
            if (isCancellation(e)) throw e
            if (isNetworkError(e)) {
                OfflineQueue.enqueue(PendingOperation(
                    type = OpType.updateBar, bar = b, userId = userId,
                    additionalPhotoFileNames = pending.map { it.name }.ifEmpty { null }))
                OfflineQueue.reportSavedOffline()
                uploadedLocalNames.forEach(PhotoCache::deletePhotoLocally)
                return b
            }
            cleanupHardFailure(mainName, pending, uploadedLocalNames, uploadedURLs)
            throw e
        }
    }

    /** Delete a tasting (offline-aware). The caller has already removed it optimistically. */
    suspend fun deleteBar(bar: ChocolateBar, userId: String) {
        PhotoCache.deletePhotoLocally(bar.photoFileName)
        // Offline-created bar that was never synced: it only exists as a pending op — drop
        // it so the next drain doesn't re-insert a deleted bar.
        val rid = bar.remoteId ?: run { OfflineQueue.removePendingBarOps(bar.id); return }
        try {
            BarRepository.deleteBar(rid)
            if (bar.photoURL != null) runCatching { PhotoRepository.deletePhoto(userId, rid) }
            OfflineQueue.removePendingBarOps(bar.id)
        } catch (e: Throwable) {
            if (isCancellation(e)) throw e
            if (isNetworkError(e)) {
                OfflineQueue.enqueue(PendingOperation(type = OpType.deleteBar, bar = bar, userId = userId))
                OfflineQueue.reportSavedOffline()
                return
            }
            throw e
        }
    }

    /** Insert a wishlist item (offline-aware). */
    suspend fun addWishlist(
        item: WishlistItem,
        mainImage: Bitmap?,
        userId: String,
        onOptimistic: (WishlistItem) -> Unit = {},
    ): WishlistItem {
        val mainName = mainImage?.let { PhotoCache.savePhotoLocally(it) }
        var w = item.copy(photoFileName = mainName ?: item.photoFileName)
        onOptimistic(w)
        try {
            val rid = WishlistRepository.insertWishlistItem(w, userId)
            w = w.copy(remoteId = rid)
            if (mainImage != null) {
                w = w.copy(photoURL = PhotoRepository.uploadPhoto(mainImage, userId, rid))
                WishlistRepository.updateWishlistItem(w, rid)
            }
            PhotoCache.deletePhotoLocally(mainName)
            return w.copy(photoFileName = null)
        } catch (e: Throwable) {
            if (isCancellation(e)) throw e
            if (isNetworkError(e)) {
                OfflineQueue.enqueue(PendingOperation(
                    type = if (w.remoteId != null) OpType.updateWishlist else OpType.addWishlist,
                    wishlistItem = w, userId = userId))
                OfflineQueue.reportSavedOffline()
                return w
            }
            PhotoCache.deletePhotoLocally(mainName)
            throw e
        }
    }

    /** Update a wishlist item (offline-aware). */
    suspend fun updateWishlist(
        item: WishlistItem,
        previous: WishlistItem,
        mainImage: Bitmap?,
        userId: String,
        onOptimistic: (WishlistItem) -> Unit = {},
    ): WishlistItem {
        val mainName = mainImage?.let { PhotoCache.savePhotoLocally(it) }
        var w = item.copy(photoFileName = mainName ?: item.photoFileName)
        onOptimistic(w)
        // Offline-created item with no cloud row yet: fold into its pending add (dedup by id).
        if (w.remoteId == null) {
            OfflineQueue.enqueue(PendingOperation(type = OpType.addWishlist, wishlistItem = w, userId = userId))
            if (previous.photoFileName != null && previous.photoFileName != w.photoFileName) {
                PhotoCache.deletePhotoLocally(previous.photoFileName)
            }
            return w
        }
        val rid = w.remoteId!!
        try {
            if (mainImage != null) w = w.copy(photoURL = PhotoRepository.uploadPhoto(mainImage, userId, rid))
            WishlistRepository.updateWishlistItem(w, rid)
            if (previous.photoURL != null && w.photoURL == null) runCatching { PhotoRepository.deletePhoto(userId, rid) }
            PhotoCache.deletePhotoLocally(mainName)
            return w.copy(photoFileName = null)
        } catch (e: Throwable) {
            if (isCancellation(e)) throw e
            if (isNetworkError(e)) {
                OfflineQueue.enqueue(PendingOperation(type = OpType.updateWishlist, wishlistItem = w, userId = userId))
                OfflineQueue.reportSavedOffline()
                return w
            }
            PhotoCache.deletePhotoLocally(mainName)
            throw e
        }
    }

    /** Remove a wishlist item (offline-aware; used standalone and when promoting to Tried). */
    suspend fun removeWishlist(item: WishlistItem, userId: String) {
        PhotoCache.deletePhotoLocally(item.photoFileName)
        val rid = item.remoteId ?: run { OfflineQueue.removePendingWishlistOps(item.id); return }
        try {
            WishlistRepository.deleteWishlistItem(rid)
            if (item.photoURL != null) runCatching { PhotoRepository.deletePhoto(userId, rid) }
            OfflineQueue.removePendingWishlistOps(item.id)
        } catch (e: Throwable) {
            if (isCancellation(e)) throw e
            if (isNetworkError(e)) {
                OfflineQueue.enqueue(PendingOperation(type = OpType.deleteWishlist, wishlistItem = item, userId = userId))
                OfflineQueue.reportSavedOffline()
                return
            }
            throw e
        }
    }

    // ── Shared offline/cleanup helpers ───────────────────────────────────────────

    /** Network error after a bar write: enqueue for retry (addBar if the row never got
     *  inserted, else updateBar) and keep the optimistic copy on screen. */
    private fun enqueueBar(b: ChocolateBar, pending: List<ExtraUpload>, userId: String): ChocolateBar {
        OfflineQueue.enqueue(PendingOperation(
            type = if (b.remoteId != null) OpType.updateBar else OpType.addBar,
            bar = b, userId = userId,
            additionalPhotoFileNames = pending.map { it.name }.ifEmpty { null }))
        OfflineQueue.reportSavedOffline()
        return b
    }

    /** Success: cloud has the photos, so the local copies are redundant. */
    private fun cleanupLocal(mainName: String?, uploadedLocalNames: List<String>) {
        PhotoCache.deletePhotoLocally(mainName)
        uploadedLocalNames.forEach(PhotoCache::deletePhotoLocally)
    }

    /** Hard (non-network) failure: drop every local file and orphaned cloud object. */
    private suspend fun cleanupHardFailure(
        mainName: String?,
        pending: List<ExtraUpload>,
        uploadedLocalNames: List<String>,
        uploadedURLs: List<String>,
    ) {
        PhotoCache.deletePhotoLocally(mainName)
        pending.forEach { PhotoCache.deletePhotoLocally(it.name) }
        uploadedLocalNames.forEach(PhotoCache::deletePhotoLocally)
        if (uploadedURLs.isNotEmpty()) runCatching { PhotoRepository.deletePhotoURLs(uploadedURLs) }
    }
}

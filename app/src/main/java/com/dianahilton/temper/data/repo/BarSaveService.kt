package com.dianahilton.temper.data.repo

import android.graphics.Bitmap
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.WishlistItem

/**
 * Composes [BarRepository]/[WishlistRepository] row writes with [PhotoRepository]
 * uploads into the higher-level "save a bar / wishlist item with its photos"
 * operations the Add/Edit screen needs. Ported from the happy path of iOS
 * `DataManager.addBar/updateBar/addToWishlist/updateWishlistItem/removeFromWishlist`.
 *
 * Divergence from iOS (documented project-wide deferrals): no offline queue and no
 * local photo cache — these run online and throw on failure, and the caller
 * (HomeViewModel) reverts its optimistic state and reloads. Photo ordering matches
 * iOS exactly: insert the row first to obtain the id, upload the hero + extras
 * against that id, then write the resulting URLs back to the row.
 */
object BarSaveService {

    /**
     * Insert a new tasting, then upload its hero + extra photos and persist the
     * URLs. Returns the bar with `remoteId` (and any photo URLs) populated; the
     * local `id` is preserved so an optimistic insert can be replaced in place.
     */
    suspend fun addBar(
        bar: ChocolateBar,
        mainImage: Bitmap?,
        extraImages: List<Bitmap>,
        userId: String,
    ): ChocolateBar {
        val rid = BarRepository.insertBar(bar, userId)
        var photoURL = bar.photoURL
        val urls = bar.photoURLs.toMutableList()
        if (mainImage != null) {
            photoURL = PhotoRepository.uploadPhoto(mainImage, userId, rid)
        }
        for (img in extraImages) {
            urls.add(PhotoRepository.uploadAdditionalPhoto(img, userId, rid))
        }
        val saved = bar.copy(remoteId = rid, photoURL = photoURL, photoURLs = urls)
        // Only round-trips back to the row when there's something new to persist,
        // matching iOS (`if image != nil || !extrasUploaded.isEmpty`).
        if (mainImage != null || extraImages.isNotEmpty()) {
            BarRepository.updateBar(saved)
        }
        return saved
    }

    /**
     * Update an existing tasting: upload a replacement hero / new extras, write the
     * row, then clean up storage objects the user dropped (cleared hero, removed
     * extras). [previous] is the pre-edit bar, used to detect those removals.
     */
    suspend fun updateBar(
        bar: ChocolateBar,
        previous: ChocolateBar,
        mainImage: Bitmap?,
        newExtraImages: List<Bitmap>,
        userId: String,
    ): ChocolateBar {
        val rid = bar.remoteId ?: return bar // never synced — nothing to update
        var photoURL = bar.photoURL
        val urls = bar.photoURLs.toMutableList() // the extras the user kept
        if (mainImage != null) {
            photoURL = PhotoRepository.uploadPhoto(mainImage, userId, rid)
        }
        for (img in newExtraImages) {
            urls.add(PhotoRepository.uploadAdditionalPhoto(img, userId, rid))
        }
        val saved = bar.copy(photoURL = photoURL, photoURLs = urls)
        BarRepository.updateBar(saved)

        // Hero cleared (had one, now none) → remove the canonical object.
        if (previous.photoURL != null && photoURL == null) {
            runCatching { PhotoRepository.deletePhoto(userId, rid) }
        }
        // Extras the user removed during the edit → delete their storage objects.
        val kept = urls.toSet()
        val removed = previous.photoURLs.filterNot { it in kept }
        if (removed.isNotEmpty()) {
            runCatching { PhotoRepository.deletePhotoURLs(removed) }
        }
        return saved
    }

    /** Insert a wishlist item, then upload + persist its single photo. */
    suspend fun addWishlist(item: WishlistItem, mainImage: Bitmap?, userId: String): WishlistItem {
        val rid = WishlistRepository.insertWishlistItem(item, userId)
        var saved = item.copy(remoteId = rid)
        if (mainImage != null) {
            val url = PhotoRepository.uploadPhoto(mainImage, userId, rid)
            saved = saved.copy(photoURL = url)
            WishlistRepository.updateWishlistItem(saved, rid)
        }
        return saved
    }

    /** Update a wishlist item: replace its photo if a new one was picked, write the
     *  row, and remove the old storage object if the photo was cleared. */
    suspend fun updateWishlist(
        item: WishlistItem,
        previous: WishlistItem,
        mainImage: Bitmap?,
        userId: String,
    ): WishlistItem {
        val rid = item.remoteId ?: return item
        var photoURL = item.photoURL
        if (mainImage != null) {
            photoURL = PhotoRepository.uploadPhoto(mainImage, userId, rid)
        }
        val saved = item.copy(photoURL = photoURL)
        WishlistRepository.updateWishlistItem(saved, rid)
        if (previous.photoURL != null && photoURL == null) {
            runCatching { PhotoRepository.deletePhoto(userId, rid) }
        }
        return saved
    }

    /** Remove a wishlist item (used standalone and when promoting one to Tried). */
    suspend fun removeWishlist(item: WishlistItem, userId: String) {
        val rid = item.remoteId ?: return
        WishlistRepository.deleteWishlistItem(rid)
        if (item.photoURL != null) {
            runCatching { PhotoRepository.deletePhoto(userId, rid) }
        }
    }
}

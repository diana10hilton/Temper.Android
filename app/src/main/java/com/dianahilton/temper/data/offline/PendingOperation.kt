package com.dianahilton.temper.data.offline

import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.WishlistItem
import kotlinx.serialization.Serializable
import java.util.UUID

/** The kinds of write the offline queue replays, ported from iOS
 *  `PendingOperation.OpType`. */
@Serializable
enum class OpType {
    addBar, updateBar, deleteBar,
    addWishlist, updateWishlist, deleteWishlist,
    updateProfile, markPasswordSet,
}

/**
 * A queued offline write, ported from iOS `PendingOperation` (Models.swift). Persisted
 * as JSON in SharedPreferences and replayed by [OfflineQueue.drain] once connectivity
 * returns.
 *
 * `bar` / `wishlistItem` carry the full payload (both are `@Serializable`). Photos that
 * still need uploading travel as local-cache filenames in [additionalPhotoFileNames]
 * (Bitmaps aren't serializable; the bytes live on disk via
 * [com.dianahilton.temper.data.util.PhotoCache]). [failureCount] lets the drain drop
 * poison-pill ops instead of looping forever. Profile edits carry their text fields
 * inline — the avatar isn't replayed offline, matching iOS drain's `image: nil`.
 */
@Serializable
data class PendingOperation(
    val id: String = UUID.randomUUID().toString(),
    val type: OpType,
    val bar: ChocolateBar? = null,
    val wishlistItem: WishlistItem? = null,
    val userId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val additionalPhotoFileNames: List<String>? = null,
    val failureCount: Int = 0,
    val profileName: String? = null,
    val profileBio: String? = null,
    val profileUsername: String? = null,
    val profileAvatarUrl: String? = null,
)

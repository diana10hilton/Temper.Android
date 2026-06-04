package com.dianahilton.temper.ui.addbar

import android.graphics.Bitmap
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.WishlistItem

/** Which list a brand-new entry targets when the FAB opens the screen directly
 *  (mirrors iOS `AddBarInitialList`). */
enum class AddBarInitialList { TRIED, WISHLIST }

/**
 * How the Add/Edit screen was opened. Exactly one of the editing entities is set
 * for an edit; a brand-new entry sets neither (optionally with [initialList]).
 * [startAsTried] drives the wishlist→tried promotion path.
 */
data class AddBarRequest(
    val editingBar: ChocolateBar? = null,
    val editingWishlist: WishlistItem? = null,
    val startAsTried: Boolean = false,
    val initialList: AddBarInitialList? = null,
)

/**
 * The persisted-ready output of the form, handed to [com.dianahilton.temper.ui.home.HomeViewModel]
 * so the actual save runs on a scope that survives the screen's dismissal (mirroring
 * iOS dismissing the sheet while `DataManager`'s task finishes the upload). Bitmaps
 * are already decoded; the ViewModel only orchestrates upload + state update.
 */
sealed interface AddBarResult {
    data class TriedNew(val bar: ChocolateBar, val main: Bitmap?, val extras: List<Bitmap>) : AddBarResult
    data class TriedEdit(
        val bar: ChocolateBar,
        val previous: ChocolateBar,
        val main: Bitmap?,
        val newExtras: List<Bitmap>,
    ) : AddBarResult
    data class WishlistNew(val item: WishlistItem, val main: Bitmap?) : AddBarResult
    data class WishlistEdit(val item: WishlistItem, val previous: WishlistItem, val main: Bitmap?) : AddBarResult
    /** Wishlist entry promoted to a tasting: add the bar, drop the wishlist row. */
    data class Promote(
        val bar: ChocolateBar,
        val main: Bitmap?,
        val extras: List<Bitmap>,
        val wishlist: WishlistItem,
    ) : AddBarResult
}

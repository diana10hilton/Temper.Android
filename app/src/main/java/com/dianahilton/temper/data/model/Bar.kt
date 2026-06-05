@file:Suppress("PropertyName") // DB-row DTOs mirror Postgres snake_case columns 1:1.

package com.dianahilton.temper.data.model

import kotlinx.serialization.Serializable

/**
 * Models for tasting entries (`bars`) and the pre-tasting wishlist
 * (`wishlist_items`). Ported from iOS `Models.swift`.
 *
 * Two flavors per concept, exactly like iOS:
 *   • a **domain** model (camelCase, app-facing) — `ChocolateBar`, `WishlistItem`
 *   • a **DB row** (`DB…`, snake_case, `@Serializable`) decoded straight from
 *     Postgres, with a `toBar()` / `toItem()` mapper to the domain model.
 *
 * IDs are `String` (Postgres `uuid` arrives as a string); `remoteId` mirrors iOS
 * but on Android — without the offline queue — it always equals `id` once synced.
 */

/** Mirrors iOS `ChocolateBar.ChocolateType` (rawValue is the stored column value).
 *  The per-type gradients/badge colors live in the UI layer, not here.
 *  `@Serializable` so it round-trips inside a persisted offline [PendingOperation]. */
@Serializable
enum class ChocolateType(val raw: String) {
    DARK("Dark"),
    MILK("Milk"),
    WHITE("White");

    companion object {
        /** Exact-then-case-insensitive match; defaults to [DARK] like iOS's
         *  `ChocolateType(rawValue:) ?? .dark`. */
        fun fromRaw(raw: String?): ChocolateType =
            entries.firstOrNull { it.raw.equals(raw, ignoreCase = true) } ?: DARK
    }
}

/** Shared surface so stats can be computed over both [ChocolateBar] and
 *  [DBCommunityEntry] (iOS `BarStatsSource`). */
interface BarStatsSource {
    val rating: Double
    val cacao: Int
    val origin: String
    val brand: String
    val name: String
    val statsTags: List<String>
    val statsDateISO: String?
}

/** A logged tasting (domain model). `@Serializable` so an unsynced bar can be persisted
 *  in the offline queue (iOS `ChocolateBar: Codable`). */
@Serializable
data class ChocolateBar(
    val id: String,
    val remoteId: String? = null,
    override val brand: String,
    override val name: String,
    override val rating: Double,
    override val cacao: Int,
    override val origin: String,
    val region: String,
    val inclusions: String = "",
    val makerOrigin: String = "",
    val type: ChocolateType,
    val tags: List<String> = emptyList(),
    val notes: String = "",
    val date: String,                  // "yyyy-MM-dd" (older rows may be "yyyy-MM")
    val photoFileName: String? = null, // local disk cache
    val photoURL: String? = null,      // main photo CDN URL
    val photoURLs: List<String> = emptyList(), // extra photos (swipeable gallery)
    val isPublic: Boolean = false,
    val createdAt: String? = null,     // ISO 8601 from DB
    // Per-axis scores; null for legacy bars saved before the breakdown existed.
    val scoreLook: Double? = null,
    val scoreAroma: Double? = null,
    val scoreFlavor: Double? = null,
    val scoreTexture: Double? = null,
    val scoreFinish: Double? = null,
) : BarStatsSource {
    override val statsTags: List<String> get() = tags
    override val statsDateISO: String? get() = createdAt
}

/** A pre-tasting wish (domain model). `@Serializable` for the offline queue. */
@Serializable
data class WishlistItem(
    val id: String,
    val remoteId: String? = null,
    val brand: String,
    val name: String,
    val cacao: Int,
    val origin: String,
    val region: String,
    val inclusions: String = "",
    val makerOrigin: String = "",
    val type: ChocolateType,
    val tags: List<String> = emptyList(),
    val notes: String = "",            // pre-tasting impressions, kept when promoting to Tried
    val photoFileName: String? = null,
    val photoURL: String? = null,
    val createdAt: String? = null,
)

// ── DB rows (snake_case = Postgres column names) ────────────────────────────

@Serializable
data class DBBar(
    val id: String,
    val user_id: String,
    val brand: String,
    val name: String,
    val rating: Double,
    val cacao: Int,
    val origin: String,
    val region: String,
    val inclusions: String? = null,
    val maker_origin: String? = null,
    val chocolate_type: String,
    val tags: List<String> = emptyList(),
    val notes: String,
    val date_tried: String,
    val photo_url: String? = null,
    val photo_urls: List<String>? = null,
    val is_public: Boolean,
    val created_at: String? = null,
    val score_look: Double? = null,
    val score_aroma: Double? = null,
    val score_flavor: Double? = null,
    val score_texture: Double? = null,
    val score_finish: Double? = null,
) {
    fun toBar() = ChocolateBar(
        id = id, remoteId = id,
        brand = brand, name = name, rating = rating, cacao = cacao,
        origin = origin, region = region,
        inclusions = inclusions.orEmpty(), makerOrigin = maker_origin.orEmpty(),
        type = ChocolateType.fromRaw(chocolate_type),
        tags = tags, notes = notes, date = date_tried,
        photoFileName = null, photoURL = photo_url, photoURLs = photo_urls.orEmpty(),
        isPublic = is_public, createdAt = created_at,
        scoreLook = score_look, scoreAroma = score_aroma, scoreFlavor = score_flavor,
        scoreTexture = score_texture, scoreFinish = score_finish,
    )
}

@Serializable
data class DBWishlistItem(
    val id: String,
    val user_id: String,
    val brand: String,
    val name: String,
    val cacao: Int,
    val origin: String,
    val region: String,
    val inclusions: String? = null,
    val maker_origin: String? = null,
    val chocolate_type: String,
    val tags: List<String> = emptyList(),
    val notes: String? = null,
    val photo_url: String? = null,
    val created_at: String? = null,
) {
    fun toItem() = WishlistItem(
        id = id, remoteId = id,
        brand = brand, name = name, cacao = cacao,
        origin = origin, region = region,
        inclusions = inclusions.orEmpty(), makerOrigin = maker_origin.orEmpty(),
        type = ChocolateType.fromRaw(chocolate_type),
        tags = tags, notes = notes.orEmpty(),
        photoFileName = null, photoURL = photo_url, createdAt = created_at,
    )
}

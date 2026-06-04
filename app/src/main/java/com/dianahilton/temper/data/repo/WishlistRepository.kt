@file:Suppress("PropertyName") // Insert/update payloads mirror Postgres snake_case columns 1:1.

package com.dianahilton.temper.data.repo

import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.DBWishlistItem
import com.dianahilton.temper.data.model.WishlistItem
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.Serializable

/**
 * Pre-tasting wishlist CRUD. Ported from the wishlist section of iOS `TemperDB.swift`.
 * NOTE: the table is `wishlist` (not `wishlist_items`); the iOS code uses that name.
 * Methods throw on failure; the ViewModel maps errors to copy. [userId] is required
 * on insert so the `auth.uid() = user_id` RLS policy passes.
 */
object WishlistRepository {
    private val client get() = SupabaseModule.client

    /** The user's wishlist, newest first. */
    suspend fun fetchWishlist(userId: String): List<WishlistItem> =
        client.postgrest.from("wishlist")
            .select {
                filter { eq("user_id", userId) }
                order("created_at", Order.DESCENDING)
            }
            .decodeList<DBWishlistItem>()
            .map { it.toItem() }

    /** Insert a wishlist item and return the new row's id. */
    suspend fun insertWishlistItem(item: WishlistItem, userId: String): String {
        val payload = InsertWishlistPayload(
            user_id = userId,
            brand = item.brand, name = item.name,
            origin = item.origin, region = item.region,
            inclusions = item.inclusions, maker_origin = item.makerOrigin,
            chocolate_type = item.type.raw, cacao = item.cacao,
            tags = item.tags, notes = item.notes, photo_url = item.photoURL,
        )
        return client.postgrest.from("wishlist")
            .insert(payload) { select() }
            .decodeSingle<DBWishlistItem>()
            .id
    }

    suspend fun deleteWishlistItem(id: String) {
        client.postgrest.from("wishlist").delete { filter { eq("id", id) } }
    }

    suspend fun updateWishlistItem(item: WishlistItem, id: String) {
        val payload = UpdateWishlistPayload(
            brand = item.brand, name = item.name,
            origin = item.origin, region = item.region,
            inclusions = item.inclusions, maker_origin = item.makerOrigin,
            chocolate_type = item.type.raw, cacao = item.cacao,
            tags = item.tags, notes = item.notes, photo_url = item.photoURL,
        )
        client.postgrest.from("wishlist")
            .update(payload) { filter { eq("id", id) } }
    }
}

// ── Wire payloads (snake_case = Postgres columns) ────────────────────────────

@Serializable
private data class InsertWishlistPayload(
    val user_id: String,
    val brand: String,
    val name: String,
    val origin: String,
    val region: String,
    val inclusions: String,
    val maker_origin: String,
    val chocolate_type: String,
    val cacao: Int,
    val tags: List<String>,
    val notes: String,
    val photo_url: String? = null,
)

@Serializable
private data class UpdateWishlistPayload(
    val brand: String,
    val name: String,
    val origin: String,
    val region: String,
    val inclusions: String,
    val maker_origin: String,
    val chocolate_type: String,
    val cacao: Int,
    val tags: List<String>,
    val notes: String,
    val photo_url: String? = null,
)

@file:Suppress("PropertyName") // Insert/update payloads mirror Postgres snake_case columns 1:1.

package com.dianahilton.temper.data.repo

import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.DBBar
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.Serializable

/**
 * Tasting-log (`bars`) CRUD. Ported from the bars section of iOS `TemperDB.swift`.
 * Methods throw on failure; the caller (ViewModel) maps errors to user-facing copy,
 * the same way iOS funnels everything through `friendlyError`.
 *
 * [userId] is the signed-in user's id (a Postgres `uuid` carried as a string). The
 * RLS policy compares `auth.uid() = user_id`, so it must be written on insert — a
 * String serialises to the same JSON the uuid column accepts.
 */
object BarRepository {
    private val client get() = SupabaseModule.client

    /** All of the user's bars, newest first (mirrors `order created_at desc`). */
    suspend fun fetchBars(userId: String): List<ChocolateBar> =
        client.postgrest.from("bars")
            .select {
                filter { eq("user_id", userId) }
                order("created_at", Order.DESCENDING)
            }
            .decodeList<DBBar>()
            .map { it.toBar() }

    /** Insert a new tasting and return the new row's id. */
    suspend fun insertBar(bar: ChocolateBar, userId: String): String {
        val payload = InsertBarPayload(
            user_id = userId,
            brand = bar.brand, name = bar.name,
            origin = bar.origin, region = bar.region,
            inclusions = bar.inclusions, maker_origin = bar.makerOrigin,
            chocolate_type = bar.type.raw, notes = bar.notes,
            date_tried = bar.date, rating = bar.rating, cacao = bar.cacao,
            tags = bar.tags, photo_url = bar.photoURL, photo_urls = bar.photoURLs,
            is_public = bar.isPublic,
            score_look = bar.scoreLook, score_aroma = bar.scoreAroma,
            score_flavor = bar.scoreFlavor, score_texture = bar.scoreTexture,
            score_finish = bar.scoreFinish,
        )
        // `select()` echoes the inserted row back; decodeSingle == decodeList().first(),
        // so we deliberately do NOT add `single()` (that would return an object, not
        // the array decodeSingle expects).
        return client.postgrest.from("bars")
            .insert(payload) { select() }
            .decodeSingle<DBBar>()
            .id
    }

    /** Update an existing tasting. No-op when [ChocolateBar.remoteId] is null
     *  (never synced) — mirrors the iOS `guard let rid` early return. */
    suspend fun updateBar(bar: ChocolateBar) {
        val rid = bar.remoteId ?: return
        val payload = UpdateBarPayload(
            brand = bar.brand, name = bar.name,
            origin = bar.origin, region = bar.region,
            inclusions = bar.inclusions, maker_origin = bar.makerOrigin,
            chocolate_type = bar.type.raw, notes = bar.notes,
            date_tried = bar.date, rating = bar.rating, cacao = bar.cacao,
            tags = bar.tags, photo_url = bar.photoURL, photo_urls = bar.photoURLs,
            is_public = bar.isPublic,
            score_look = bar.scoreLook, score_aroma = bar.scoreAroma,
            score_flavor = bar.scoreFlavor, score_texture = bar.scoreTexture,
            score_finish = bar.scoreFinish,
        )
        client.postgrest.from("bars")
            .update(payload) { filter { eq("id", rid) } }
    }

    suspend fun deleteBar(id: String) {
        client.postgrest.from("bars").delete { filter { eq("id", id) } }
    }

    /** Flip a single bar's public visibility (the "Share to community" toggle). */
    suspend fun setBarPublic(id: String, isPublic: Boolean) {
        client.postgrest.from("bars")
            .update(SetPublicPayload(is_public = isPublic)) { filter { eq("id", id) } }
    }
}

// ── Wire payloads (snake_case = Postgres columns) ────────────────────────────
// Nullable fields default to null so kotlinx omits them when null (encodeDefaults
// is off), matching Swift's `encodeIfPresent` for nil optionals. Non-null fields
// without defaults are always sent — including empty `tags`/`photo_urls` arrays,
// exactly like the iOS payload structs.

@Serializable
private data class InsertBarPayload(
    val user_id: String,
    val brand: String,
    val name: String,
    val origin: String,
    val region: String,
    val inclusions: String,
    val maker_origin: String,
    val chocolate_type: String,
    val notes: String,
    val date_tried: String,
    val rating: Double,
    val cacao: Int,
    val tags: List<String>,
    val photo_url: String? = null,
    val photo_urls: List<String>,
    val is_public: Boolean,
    val score_look: Double? = null,
    val score_aroma: Double? = null,
    val score_flavor: Double? = null,
    val score_texture: Double? = null,
    val score_finish: Double? = null,
)

@Serializable
private data class UpdateBarPayload(
    val brand: String,
    val name: String,
    val origin: String,
    val region: String,
    val inclusions: String,
    val maker_origin: String,
    val chocolate_type: String,
    val notes: String,
    val date_tried: String,
    val rating: Double,
    val cacao: Int,
    val tags: List<String>,
    val photo_url: String? = null,
    val photo_urls: List<String>,
    val is_public: Boolean,
    val score_look: Double? = null,
    val score_aroma: Double? = null,
    val score_flavor: Double? = null,
    val score_texture: Double? = null,
    val score_finish: Double? = null,
)

@Serializable
private data class SetPublicPayload(val is_public: Boolean)

@file:Suppress("PropertyName") // Insert/update payloads mirror Postgres snake_case columns 1:1.

package com.dianahilton.temper.data.repo

import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.DBBarAffiliate
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.Serializable

/**
 * Moderator-curated affiliate-link catalog. Reads come from the
 * `bar_affiliates_with_stats` view (catalog row + community-rating aggregates);
 * writes go to the base `bar_affiliates` table and are moderator-only — RLS makes
 * a non-moderator write throw. Ported from the bar-affiliates section of iOS
 * `TemperDB.swift`.
 */
object AffiliateRepository {
    private val client get() = SupabaseModule.client

    /** All catalog rows + joined rating aggregates, newest-updated first. Feeds
     *  the moderator dashboard. */
    suspend fun fetchBarAffiliates(): List<DBBarAffiliate> =
        client.postgrest.from("bar_affiliates_with_stats")
            .select { order("updated_at", Order.DESCENDING) }
            .decodeList()

    /**
     * Look up an existing catalog row by normalized brand+name+cacao, or null.
     * The "add link" flow calls this first to detect a conflict and surface the
     * "replacing existing link" confirmation. Normalization mirrors the SQL
     * generated columns — see [normalizedBarKey].
     */
    suspend fun fetchBarAffiliateFor(brand: String, name: String, cacao: Int): DBBarAffiliate? =
        client.postgrest.from("bar_affiliates_with_stats")
            .select {
                filter {
                    eq("norm_brand", normalizedBarKey(brand))
                    eq("norm_name", normalizedBarKey(name))
                    eq("cacao", cacao)
                }
                limit(1)
            }
            .decodeList<DBBarAffiliate>()
            .firstOrNull()

    /**
     * Insert a new catalog row, then re-read it through the stats view so the
     * caller gets `avg_rating`/`post_count`. `norm_brand`/`norm_name` are STORED
     * generated columns, so they're omitted from the payload — the DB recomputes
     * them from brand/name with the same SQL regex the bars table uses. The unique
     * index on (norm_brand, norm_name, cacao) is the safety net: a conflict
     * throws. Use [updateBarAffiliate] when a row already exists (callers detect
     * that via [fetchBarAffiliateFor] before opening the editor).
     */
    suspend fun insertBarAffiliate(
        brand: String,
        name: String,
        cacao: Int,
        origin: String?,
        region: String?,
        chocolateType: String?,
        inclusions: String?,
        makerOrigin: String?,
        affiliateURL: String,
        discountCode: String?,
        sourceBarId: String?,
        moderatorId: String,
    ): DBBarAffiliate {
        val payload = InsertAffiliatePayload(
            cacao = cacao,
            brand = brand,
            name = name,
            origin = origin,
            region = region,
            chocolate_type = chocolateType,
            inclusions = inclusions,
            maker_origin = makerOrigin,
            affiliate_url = affiliateURL,
            discount_code = discountCode,
            added_by = moderatorId,
            updated_by = moderatorId,
            source_bar_id = sourceBarId,
        )
        client.postgrest.from("bar_affiliates").insert(payload)
        // Re-fetch through the stats view so the caller gets the aggregates.
        return fetchBarAffiliateFor(brand, name, cacao)
            ?: error("bar_affiliate row not found after insert")
    }

    /**
     * Update an existing catalog row by [id], then re-read through the stats view.
     * Bumps `updated_by` to the acting moderator; `added_by` is left untouched.
     */
    suspend fun updateBarAffiliate(
        id: String,
        brand: String,
        name: String,
        cacao: Int,
        origin: String?,
        region: String?,
        chocolateType: String?,
        inclusions: String?,
        makerOrigin: String?,
        affiliateURL: String,
        discountCode: String?,
        sourceBarId: String?,
        moderatorId: String,
    ): DBBarAffiliate {
        val payload = UpdateAffiliatePayload(
            cacao = cacao,
            brand = brand,
            name = name,
            origin = origin,
            region = region,
            chocolate_type = chocolateType,
            inclusions = inclusions,
            maker_origin = makerOrigin,
            affiliate_url = affiliateURL,
            discount_code = discountCode,
            updated_by = moderatorId,
            source_bar_id = sourceBarId,
        )
        client.postgrest.from("bar_affiliates")
            .update(payload) { filter { eq("id", id) } }
        return fetchBarAffiliateFor(brand, name, cacao)
            ?: error("bar_affiliate row not found after update")
    }

    suspend fun deleteBarAffiliate(id: String) {
        client.postgrest.from("bar_affiliates").delete { filter { eq("id", id) } }
    }
}

/**
 * Normalize a display string the way the migration's STORED generated columns and
 * the `get_top_bar_of_month` RPC do: trim, strip every ASCII non-alphanumeric
 * except spaces, lowercase. Used only for the client-side conflict pre-check; the
 * DB recomputes the stored columns itself.
 *
 * Deliberately matches the SQL regex `[^a-zA-Z0-9 ]` — strictly ASCII. Do NOT
 * swap in a Unicode-aware test (e.g. `Char.isLetterOrDigit()`), which would keep
 * accented characters the SQL strips and break the catalog↔bars join for any
 * non-ASCII bar (e.g. "Crème").
 */
private fun normalizedBarKey(value: String): String =
    value.trim()
        .filter { it in '0'..'9' || it in 'A'..'Z' || it in 'a'..'z' || it == ' ' }
        .lowercase()

// ── Wire payloads (snake_case = Postgres columns) ────────────────────────────

@Serializable
private data class InsertAffiliatePayload(
    val cacao: Int,
    val brand: String,
    val name: String,
    val origin: String? = null,
    val region: String? = null,
    val chocolate_type: String? = null,
    val inclusions: String? = null,
    val maker_origin: String? = null,
    val affiliate_url: String,
    val discount_code: String? = null,
    val added_by: String,
    val updated_by: String,
    val source_bar_id: String? = null,
)

@Serializable
private data class UpdateAffiliatePayload(
    val cacao: Int,
    val brand: String,
    val name: String,
    val origin: String? = null,
    val region: String? = null,
    val chocolate_type: String? = null,
    val inclusions: String? = null,
    val maker_origin: String? = null,
    val affiliate_url: String,
    val discount_code: String? = null,
    val updated_by: String,
    val source_bar_id: String? = null,
)

@file:Suppress("PropertyName") // RPC params / write payloads mirror Postgres args/columns 1:1.

package com.dianahilton.temper.data.repo

import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.BarAliasRow
import com.dianahilton.temper.data.model.BarStats
import com.dianahilton.temper.data.model.BrandStandardizeResult
import com.dianahilton.temper.data.model.MergeCandidate
import com.dianahilton.temper.data.model.StandardizedBar
import com.dianahilton.temper.data.model.StandardizedBarSort
import com.dianahilton.temper.data.model.TastingFlight
import com.dianahilton.temper.data.model.TastingFlightItem
import com.dianahilton.temper.data.model.TopBarOfMonth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Discover tab: curated tasting flights, the bar-alias catalog, the monthly top
 * bar, and the moderator-only flight-editor writes. Ported from the discover
 * section of iOS `TemperDB.swift`.
 *
 * The flight writes ([upsertFlight], [replaceFlightItems], [deleteFlight],
 * [updateFlightItemImage]) are gated server-side — the `curated_flights`/
 * `flight_items` RLS policies and the `replace_flight_items` RPC all require
 * `is_temper_moderator`, so a non-moderator's write throws rather than silently
 * succeeding. [amIModerator] re-confirms that status against the DB for
 * high-stakes UI, since the cached `UserProfile.isModerator` can be stale.
 *
 * Tasting-flight photo uploads live in [PhotoRepository] (shared bucket + JPEG
 * pipeline); [runBrandStandardization] here invokes the moderator-only edge fn.
 */
object DiscoverRepository {
    private val client get() = SupabaseModule.client

    // Edge functions can return extra fields; ignore them rather than failing.
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Published curated flights, or all flights incl. drafts when a moderator is
     * editing. Items are embedded via a nested select so it's a single
     * round-trip; [TastingFlight.items] re-sorts them by `sort_order` on read.
     */
    suspend fun fetchTastingFlights(includeDrafts: Boolean = false): List<TastingFlight> =
        client.postgrest.from("curated_flights")
            .select(Columns.raw("*, flight_items(*)")) {
                filter { if (!includeDrafts) eq("is_published", true) }
                order("sort_order", Order.ASCENDING)
                order("created_at", Order.DESCENDING)
            }
            .decodeList()

    /**
     * The approved bar-alias catalog (raw bar identity → canonical bar). Lets the
     * client fold spelling variants of the same physical bar into one identity
     * when excluding already-tried bars from recommendations.
     */
    suspend fun fetchBarAliases(): List<BarAliasRow> =
        client.postgrest.from("bar_aliases")
            .select(
                Columns.list(
                    "norm_brand", "norm_name", "cacao",
                    "canonical_brand", "canonical_name", "canonical_cacao",
                )
            ) {
                filter { eq("status", "approved") }
            }
            .decodeList()

    /**
     * Top public bar for a past calendar month, or null if none qualifies. The
     * window is computed server-side in UTC so every user worldwide sees the same
     * winner; "UTC" is passed explicitly to make that intent obvious at the call
     * site (the server ignores the value regardless). The RPC returns a set; we
     * take the first row, like iOS.
     *
     * `monthsAgo = 1` → previous calendar month (the hero "Bar of the Month");
     * `monthsAgo = 2` → the month before that (the smaller secondary card).
     */
    suspend fun fetchTopBarOfMonth(monthsAgo: Int = 1): TopBarOfMonth? =
        client.postgrest.rpc("get_top_bar_of_month", TopBarParams(tz = "UTC", months_ago = monthsAgo))
            .decodeList<TopBarOfMonth>()
            .firstOrNull()

    /**
     * Global aggregated scores for one canonical bar from the `bar_stats` view —
     * the "global score" shown when a recommendation row is expanded. The caller
     * resolves the raw (brand, name, cacao) to its canonical identity (via
     * [com.dianahilton.temper.data.discover.Recommender.canonicalBar]) and passes
     * the view's key form: [canonBrand]/[canonName] are `lower(btrim(...))` of the
     * canonical brand/name (matching the view's `canon_brand`/`canon_name` keys).
     */
    suspend fun fetchBarStats(canonBrand: String, canonName: String, cacao: Int): BarStats? =
        client.postgrest.from("bar_stats")
            .select(
                Columns.list(
                    "times_logged", "avg_rating", "avg_look",
                    "avg_aroma", "avg_flavor", "avg_texture", "avg_finish",
                )
            ) {
                filter {
                    eq("canon_brand", canonBrand)
                    eq("canon_name", canonName)
                    eq("cacao", cacao)
                }
                limit(1)
            }
            .decodeList<BarStats>()
            .firstOrNull()

    /**
     * Browse the standardized catalog (`bar_stats`) for the moderator affiliate
     * picker — full per-bar aggregates (review count + overall and per-axis
     * averages), with text search, minimum-review / minimum-rating filters, and a
     * sort. The search term is reduced to alphanumerics + spaces so it can't break
     * PostgREST's comma-separated `or()` syntax (mirrors iOS `fetchStandardizedBars`).
     */
    suspend fun fetchStandardizedBars(
        search: String = "",
        minReviews: Int = 1,
        minRating: Double = 0.0,
        sort: StandardizedBarSort = StandardizedBarSort.REVIEWS,
        limit: Int = 100,
    ): List<StandardizedBar> {
        val term = search.filter { it.isLetterOrDigit() || it == ' ' }.trim()
        return client.postgrest.from("bar_stats")
            .select(
                Columns.list(
                    "brand", "name", "cacao", "origin", "times_logged",
                    "avg_rating", "avg_look", "avg_aroma", "avg_flavor", "avg_texture", "avg_finish",
                )
            ) {
                filter {
                    if (term.isNotEmpty()) {
                        or {
                            ilike("brand", "%$term%")
                            ilike("name", "%$term%")
                        }
                    }
                    if (minReviews > 1) gte("times_logged", minReviews)
                    if (minRating > 0) gte("avg_rating", minRating)
                }
                order(sort.column, if (sort.ascending) Order.ASCENDING else Order.DESCENDING)
                limit(limit.toLong())
            }
            .decodeList()
    }

    /** Likely same-bar pairs for moderator review (moderator-gated server-side). */
    suspend fun fetchMergeCandidates(): List<MergeCandidate> =
        client.postgrest.rpc("get_bar_merge_candidates").decodeList()

    /** Merge the [fromName] canonical bucket into [toName] (moderator-gated). */
    suspend fun mergeBars(brand: String, cacao: Int, fromName: String, toName: String) {
        client.postgrest.rpc(
            "merge_bars",
            MergeBarsParams(p_brand = brand, p_cacao = cacao, p_from_name = fromName, p_to_name = toName),
        )
    }

    /** Mark a pair "not a merge" so it stops being suggested (moderator-gated). */
    suspend fun dismissMerge(canonBrand: String, cacao: Int, nameA: String, nameB: String) {
        client.postgrest.rpc(
            "dismiss_bar_merge",
            DismissMergeParams(p_canon_brand = canonBrand, p_cacao = cacao, p_name_a = nameA, p_name_b = nameB),
        )
    }

    /**
     * Server-side moderator check. `UserProfile.isModerator` can be stale (cached
     * profile, role revoked server-side), so high-stakes surfaces (the moderator
     * dashboard) reconfirm with the DB before presenting writer affordances that
     * would otherwise silently fail at the RLS layer.
     */
    suspend fun amIModerator(): Boolean =
        client.postgrest.rpc("is_temper_moderator").decodeAs()

    /**
     * Insert or update a curated flight's parent row (items are handled by
     * [replaceFlightItems]). `created_by` keeps the original author when editing
     * an existing flight and falls back to [userId] for a new draft — mirrors
     * Swift's `flight.created_by ?? userId`. Conflict resolves on the `id`
     * primary key. Nullable fields are omitted when null (kotlinx `encodeDefaults`
     * is off), so an upsert never blanks a column it didn't set — same as Swift's
     * `encodeIfPresent`.
     */
    suspend fun upsertFlight(flight: TastingFlight, userId: String) {
        val payload = UpsertFlightPayload(
            id = flight.id,
            title = flight.title,
            description = flight.description,
            sort_order = flight.sort_order,
            is_published = flight.is_published,
            created_by = flight.created_by ?: userId,
            price_label = flight.price_label,
            savings_label = flight.savings_label,
            bundle_url = flight.bundle_url,
            bundle_discount_code = flight.bundle_discount_code,
            hero_image_url = flight.hero_image_url,
        )
        client.postgrest.from("curated_flights").upsert(payload)
    }

    /**
     * Replace all items for a flight in one transaction via the
     * `replace_flight_items` RPC (server-side DELETE + INSERT) — prevents
     * concurrent moderator edits from interleaving and stops a Discover read that
     * lands mid-edit from seeing an empty flight. `sort_order` is persisted as the
     * list index, so callers pass items in the display order they want kept.
     */
    suspend fun replaceFlightItems(items: List<TastingFlightItem>, flightId: String) {
        val payload = ReplaceFlightItemsParams(
            p_flight_id = flightId,
            p_items = items.map {
                FlightItemParam(
                    id = it.id,
                    brand = it.brand, name = it.name,
                    cacao = it.cacao, origin = it.origin, description = it.description,
                    image_url = it.image_url,
                    affiliate_url = it.affiliate_url, discount_code = it.discount_code,
                )
            },
        )
        client.postgrest.rpc("replace_flight_items", payload)
    }

    /** Delete a flight; its `flight_items` rows cascade via ON DELETE CASCADE. */
    suspend fun deleteFlight(id: String) {
        client.postgrest.from("curated_flights").delete { filter { eq("id", id) } }
    }

    /**
     * Stamp an image URL onto one existing `flight_items` row. Called after a
     * per-item photo upload (via [PhotoRepository.uploadFlightPhoto]) so the upload
     * runs *after* the flight + items are persisted — a failed upload then leaves the
     * saved row intact (the storage path is deterministic, so a retry overwrites).
     */
    suspend fun updateFlightItemImage(itemId: String, imageURL: String) {
        client.postgrest.from("flight_items")
            .update(FlightItemImagePayload(image_url = imageURL)) { filter { eq("id", itemId) } }
    }

    // Tasting-flight photo uploads live in PhotoRepository.uploadFlightPhoto (the
    // bar-photos bucket + JPEG pipeline are shared with bar photos); the caller then
    // stamps the URL here via updateFlightItemImage (item) or upsertFlight's
    // hero_image_url (flight).

    /**
     * Trigger the brand-standardization job on demand (moderator/admin only — the
     * edge function verifies `is_temper_moderator` from the caller's JWT, which the
     * Supabase client attaches automatically). `scope = "all"` scans every public
     * bar and canonicalizes brand spellings not already in `bar_aliases`.
     */
    suspend fun runBrandStandardization(scope: String = "all"): BrandStandardizeResult {
        val response = client.functions.invoke("standardize-brands", StandardizeBody(scope = scope))
        return json.decodeFromString(response.bodyAsText())
    }
}

// ── RPC params + write payloads (snake_case = Postgres function args / columns) ─

@Serializable
private data class TopBarParams(val tz: String, val months_ago: Int)

@Serializable
private data class MergeBarsParams(
    val p_brand: String,
    val p_cacao: Int,
    val p_from_name: String,
    val p_to_name: String,
)

@Serializable
private data class DismissMergeParams(
    val p_canon_brand: String,
    val p_cacao: Int,
    val p_name_a: String,
    val p_name_b: String,
)

@Serializable
private data class UpsertFlightPayload(
    val id: String,
    val title: String,
    val description: String? = null,
    val sort_order: Int,
    val is_published: Boolean,
    val created_by: String,
    val price_label: String? = null,
    val savings_label: String? = null,
    val bundle_url: String? = null,
    val bundle_discount_code: String? = null,
    val hero_image_url: String? = null,
)

@Serializable
private data class ReplaceFlightItemsParams(
    val p_flight_id: String,
    val p_items: List<FlightItemParam>,
)

@Serializable
private data class FlightItemParam(
    val id: String,
    val brand: String,
    val name: String,
    val cacao: Int? = null,
    val origin: String? = null,
    val description: String? = null,
    val image_url: String? = null,
    val affiliate_url: String? = null,
    val discount_code: String? = null,
)

@Serializable
private data class FlightItemImagePayload(val image_url: String)

@Serializable
private data class StandardizeBody(val scope: String)

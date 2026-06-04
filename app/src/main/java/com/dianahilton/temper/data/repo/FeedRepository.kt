package com.dianahilton.temper.data.repo

import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.data.util.isCanonicalUuid
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.PostgrestFilterBuilder
import java.util.Locale

/**
 * Reads from the `community_feed` view. The view is `security_invoker`, so RLS is
 * evaluated as the calling user — a signed-out caller sees nothing and each row
 * honours its author's visibility. Ported from the feed/discover-input sections of
 * iOS `TemperDB.swift`. `affiliate_url`/`discount_code` are joined in by the view.
 */
object FeedRepository {
    private val client get() = SupabaseModule.client

    /**
     * Paginated public feed. Filters mirror iOS [FeedQuery]; pagination uses a
     * composite `(created_at, id)` cursor so rows that share a timestamp (batch
     * uploads) still page deterministically.
     */
    suspend fun fetchCommunityFeed(
        query: FeedQuery = FeedQuery(),
        limit: Int = 50,
        cursor: String? = null,
    ): List<DBCommunityEntry> {
        // followingOnly == empty means "follows nobody" → empty feed without a
        // round-trip, exactly like iOS.
        val following = query.followingOnly
        if (following != null && following.isEmpty()) return emptyList()

        return client.postgrest.from("community_feed")
            .select {
                filter {
                    if (following != null) {
                        isIn("user_id", following.map { it.lowercase() })
                    }
                    val q = sanitizeSearch(query.search)
                    if (q.isNotEmpty()) {
                        // Single bare `or` group: brand/name/origin/author match.
                        or {
                            ilike("brand", "%$q%")
                            ilike("name", "%$q%")
                            ilike("origin", "%$q%")
                            ilike("user_name", "%$q%")
                            ilike("username", "%$q%")
                        }
                    }
                    if (query.types.isNotEmpty()) isIn("chocolate_type", query.types)
                    if (query.brands.isNotEmpty()) isIn("brand", query.brands)
                    if (query.origins.isNotEmpty()) isIn("origin", query.origins)
                    if (query.cacaoMin > 0) gte("cacao", query.cacaoMin)
                    if (query.cacaoMax < 100) lte("cacao", query.cacaoMax)
                    if (query.ratingMin > 0) gte("rating", query.ratingMin)
                    if (query.ratingMax < 10) lte("rating", query.ratingMax)
                    // A "yyyy-MM" lower bound already sorts <= any "yyyy-MM-dd" in
                    // that month, so it works as-is; the upper bound uses a strict
                    // "< first day of next month" (see [endOfMonthBound]).
                    if (query.dateFrom.isNotEmpty()) gte("date_tried", query.dateFrom)
                    if (query.dateTo.isNotEmpty()) lt("date_tried", endOfMonthBound(query.dateTo))
                    applyCursor(cursor)
                }
                order("created_at", Order.DESCENDING)
                order("id", Order.DESCENDING)
                limit(limit.toLong())
            }
            .decodeList<DBCommunityEntry>()
    }

    /** Everything one user has shared publicly, newest first. */
    suspend fun fetchUserFeed(userId: String): List<DBCommunityEntry> =
        client.postgrest.from("community_feed")
            .select {
                filter { eq("user_id", userId) }
                order("created_at", Order.DESCENDING)
            }
            .decodeList<DBCommunityEntry>()

    /** A single community entry by id, or null if it isn't visible to the caller. */
    suspend fun fetchCommunityEntry(id: String): DBCommunityEntry? =
        client.postgrest.from("community_feed")
            .select {
                filter { eq("id", id) }
                limit(1)
            }
            .decodeList<DBCommunityEntry>()
            .firstOrNull()

    /** Pool of recent public bars fed to the client-side recommender on Discover. */
    suspend fun fetchRecommendableCommunityBars(limit: Int = 200): List<DBCommunityEntry> =
        client.postgrest.from("community_feed")
            .select {
                order("created_at", Order.DESCENDING)
                limit(limit.toLong())
            }
            .decodeList<DBCommunityEntry>()
}

/**
 * Feed filter/pagination params. Mirrors iOS `TemperDB.FeedQuery` (defaults chosen
 * so an unset filter is a no-op). `followingOnly` carries the set of followed user
 * ids; null = everyone, empty = nobody.
 */
data class FeedQuery(
    val search: String = "",
    val types: List<String> = emptyList(),
    val brands: List<String> = emptyList(),
    val origins: List<String> = emptyList(),
    val cacaoMin: Int = 0,
    val cacaoMax: Int = 100,
    val ratingMin: Double = 0.0,
    val ratingMax: Double = 10.0,
    val dateFrom: String = "",
    val dateTo: String = "",
    val followingOnly: List<String>? = null,
) {
    val hasFilters: Boolean
        get() = search.isNotEmpty() || types.isNotEmpty() || brands.isNotEmpty() ||
            origins.isNotEmpty() || cacaoMin > 0 || cacaoMax < 100 ||
            ratingMin > 0 || ratingMax < 10 || dateFrom.isNotEmpty() || dateTo.isNotEmpty()
}

// ── Feed helpers (ported from TemperDB.swift) ────────────────────────────────

private val CURSOR_TIME = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}")

/**
 * Apply the keyset-pagination cursor. A valid composite cursor is
 * `"<iso-timestamp>|<uuid>"`; it selects rows strictly older than the cursor, or
 * the same timestamp with a smaller id. Anything else is treated as a legacy
 * single-value `created_at` cursor.
 *
 * The composite condition is `created_at < t OR (created_at = t AND id < id)`.
 * postgrest-kt keeps only one bare `or` per request and the text search already
 * claims it, so the cursor's OR is wrapped in `and { or { … } }` — a distinct
 * param key that PostgREST ANDs with the search, exactly like iOS's two `or=`
 * filters combine.
 */
private fun PostgrestFilterBuilder.applyCursor(cursor: String?) {
    if (cursor == null) return
    val parts = cursor.split("|", limit = 2)
    if (parts.size == 2 && isCanonicalUuid(parts[1]) && CURSOR_TIME.containsMatchIn(parts[0])) {
        val time = parts[0]
        val id = parts[1]
        and {
            or {
                lt("created_at", time)
                and {
                    eq("created_at", time)
                    lt("id", id)
                }
            }
        }
    } else {
        lt("created_at", cursor)
    }
}

/**
 * Whitelist the free-text search to letters/digits/spaces (capped at 100 chars),
 * stripping every PostgREST/SQL-meaningful character to prevent filter injection.
 * Mirrors iOS's H4 hardening.
 */
private fun sanitizeSearch(raw: String): String =
    raw.take(100).filter { it.isLetterOrDigit() || it == ' ' }.trim()

/**
 * Given a `yyyy-MM` (or `yyyy-MM-dd`) bound, return the first day of the *next*
 * month as `yyyy-MM-01`. Used for a strict `<` upper bound — always a real
 * Gregorian date, so it's safe whether `date_tried` is stored as text or date
 * (synthesising "2026-02-31" only worked because the column is text). Ported from
 * the top-level `endOfMonthBound` in TemperDB.swift.
 */
private fun endOfMonthBound(yearMonth: String): String {
    val head = yearMonth.take(7)
    val parts = head.split("-")
    if (parts.size != 2) return yearMonth
    val year = parts[0].toIntOrNull() ?: return yearMonth
    val month = parts[1].toIntOrNull() ?: return yearMonth
    val nextMonth = if (month == 12) 1 else month + 1
    val nextYear = if (month == 12) year + 1 else year
    return String.format(Locale.US, "%04d-%02d-01", nextYear, nextMonth)
}

@file:Suppress("PropertyName") // DB/RPC DTOs mirror Postgres snake_case 1:1.

package com.dianahilton.temper.data.model

import kotlinx.serialization.Serializable
import java.net.URI
import java.util.UUID

/**
 * Discover-tab models: curated tasting flights, the "top bar of the month",
 * affiliate offers, and the canonical-bar catalog used by the recommender.
 * Ported from iOS `DiscoverModels.swift`. Recommender/stats *logic* lives in
 * `data/discover/Recommender.kt` and `data/stats/BarStatsCalculator.kt`.
 */

// ── Tasting flights (curated_flights + nested flight_items) ──────────────────

@Serializable
data class TastingFlight(
    val id: String,
    val title: String,
    val description: String? = null,
    val sort_order: Int = 0,
    val is_published: Boolean = false,
    val created_by: String? = null,
    val created_at: String? = null,
    val updated_at: String? = null,
    val flight_items: List<TastingFlightItem>? = null,
    val price_label: String? = null,
    val savings_label: String? = null,
    val bundle_url: String? = null,
    val bundle_discount_code: String? = null,
    val hero_image_url: String? = null,
) {
    /** Editorial classification label shown on the summary card's pill. */
    enum class InferredKind(val label: String) {
        ORIGIN("ORIGIN"), PERCENTAGE("%"), MAKER("MAKER"), FLIGHT("FLIGHT")
    }

    val items: List<TastingFlightItem>
        get() = (flight_items ?: emptyList()).sortedBy { it.sort_order }

    val inferredKind: InferredKind
        get() {
            val bars = items
            if (bars.size < 2) return InferredKind.FLIGHT
            val brands = bars.map { it.brand.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
            val origins = bars.mapNotNull { it.origin?.trim()?.lowercase() }.filter { it.isNotEmpty() }.toSet()
            val cacaos = bars.mapNotNull { it.cacao }
            val cacaoRange = (cacaos.maxOrNull() ?: 0) - (cacaos.minOrNull() ?: 0)
            return when {
                brands.size == 1 -> InferredKind.MAKER
                origins.size == 1 && origins.isNotEmpty() -> InferredKind.ORIGIN
                cacaoRange >= 10 -> InferredKind.PERCENTAGE
                origins.isNotEmpty() -> InferredKind.ORIGIN
                else -> InferredKind.FLIGHT
            }
        }

    /** e.g. "4 BARS · 3 REGIONS", "4 BARS · 75-90%", "3 BARS · SINGLE MAKER". */
    val statsDescriptor: String
        get() {
            val bars = items
            val count = bars.size
            val barLabel = "$count BAR${if (count == 1) "" else "S"}"
            return when (inferredKind) {
                InferredKind.ORIGIN -> {
                    val uniqueOrigins = bars.mapNotNull { it.origin?.trim() }
                        .filter { it.isNotEmpty() }.toSet().toList()
                    if (uniqueOrigins.size == 1) "$barLabel · ${uniqueOrigins[0].uppercase()}"
                    else "$barLabel · ${uniqueOrigins.size} REGIONS"
                }
                InferredKind.PERCENTAGE -> {
                    val cacaos = bars.mapNotNull { it.cacao }
                    val lo = cacaos.minOrNull(); val hi = cacaos.maxOrNull()
                    when {
                        lo != null && hi != null && lo != hi -> "$barLabel · $lo-$hi%"
                        cacaos.isNotEmpty() -> "$barLabel · ${cacaos.first()}%"
                        else -> barLabel
                    }
                }
                InferredKind.MAKER -> "$barLabel · SINGLE MAKER"
                InferredKind.FLIGHT -> barLabel
            }
        }

    val hasBundleOffer: Boolean get() = !bundle_url?.trim().isNullOrEmpty()
    val hasItemShopOptions: Boolean get() = items.any { !it.affiliate_url.isNullOrEmpty() }
    val hasAnyShopOption: Boolean get() = hasBundleOffer || hasItemShopOptions

    companion object {
        fun newDraft() = TastingFlight(id = UUID.randomUUID().toString(), title = "", flight_items = emptyList())
    }
}

@Serializable
data class TastingFlightItem(
    val id: String,
    val flight_id: String,
    val brand: String,
    val name: String,
    val cacao: Int? = null,
    val origin: String? = null,
    val description: String? = null,
    val image_url: String? = null,
    val affiliate_url: String? = null,
    val discount_code: String? = null,
    val sort_order: Int = 0,
    val created_at: String? = null,
) {
    companion object {
        fun newDraft(flightId: String, order: Int) =
            TastingFlightItem(id = UUID.randomUUID().toString(), flight_id = flightId, brand = "", name = "", sort_order = order)
    }
}

// ── Affiliate offer (one sheet for item / bundle / top-bar / community) ───────

/** Generic affiliate offer describing a single item, a whole-flight bundle, the
 *  month's top bar, or a community post. Domain type (not decoded directly). */
data class AffiliateOffer(
    val id: String,
    val brand: String,        // upper-case eyebrow ("" hides the eyebrow line)
    val name: String,
    val cacao: Int? = null,
    val origin: String? = null,
    val description: String? = null,
    val imageURL: String? = null,
    val affiliateURL: String? = null,
    val discountCode: String? = null,
) {
    /** Normalized, web-safe URL string to open, or null when unusable. */
    val resolvedURL: String? get() = resolveURL(affiliateURL)

    companion object {
        fun forItem(item: TastingFlightItem) = AffiliateOffer(
            id = item.id, brand = item.brand, name = item.name, cacao = item.cacao,
            origin = item.origin, description = item.description, imageURL = item.image_url,
            affiliateURL = item.affiliate_url, discountCode = item.discount_code,
        )

        fun forFlightBundle(flight: TastingFlight): AffiliateOffer? {
            val url = flight.bundle_url
            if (url.isNullOrEmpty()) return null
            return AffiliateOffer(
                id = flight.id, brand = "TASTING FLIGHT", name = flight.title,
                description = flight.description, affiliateURL = url,
                discountCode = flight.bundle_discount_code,
            )
        }

        fun forTopBar(top: TopBarOfMonth): AffiliateOffer? {
            val url = top.affiliate_url
            if (url.isNullOrEmpty()) return null
            return AffiliateOffer(
                id = top.representative_id, brand = top.brand, name = top.name, cacao = top.cacao,
                imageURL = top.photo_url, affiliateURL = url, discountCode = top.discount_code,
            )
        }

        fun forCommunityEntry(entry: DBCommunityEntry): AffiliateOffer? {
            val url = entry.affiliate_url
            if (url.isNullOrEmpty()) return null
            return AffiliateOffer(
                id = entry.id, brand = entry.brand, name = entry.name, cacao = entry.cacao,
                origin = entry.origin.ifEmpty { null }, imageURL = entry.photo_url,
                affiliateURL = url, discountCode = entry.discount_code,
            )
        }

        /**
         * Shared parser used by both [resolvedURL] and the moderator editor's
         * pre-save validation — keep them in lockstep so a URL the editor
         * accepts is the same one the shop sheet opens. Requires http/https,
         * a host with a dot and a 2+ letter TLD. Mirrors iOS `resolveURL(from:)`.
         */
        fun resolveURL(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val lower = trimmed.lowercase()
            val normalized = if (lower.startsWith("http://") || lower.startsWith("https://")) trimmed
            else "https://$trimmed"
            val uri = try { URI(normalized) } catch (_: Exception) { return null }
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase() ?: return null
            if (host.isEmpty() || host.contains(" ") || !host.contains(".")) return null
            // Mirror iOS `host.split(separator: ".").last`, which omits empty
            // segments — so a trailing-dot FQDN ("example.com.") still yields "com".
            val tld = host.split(".").lastOrNull { it.isNotEmpty() } ?: return null
            if (tld.length < 2 || !tld.all { it.isLetter() }) return null
            return normalized
        }
    }
}

// ── Top bar of the month (get_top_bar_of_month RPC return shape) ─────────────

@Serializable
data class TopBarOfMonth(
    val norm_brand: String = "",
    val norm_name: String = "",
    val cacao: Int = 0,
    val brand: String = "",
    val name: String = "",
    val photo_url: String? = null,
    val representative_id: String,
    val avg_rating: Double = 0.0,
    val post_count: Int = 0,
    val affiliate_url: String? = null,
    val discount_code: String? = null,
    val month_start: String? = null, // "yyyy-MM-dd" start of the aggregated month
) {
    val id: String get() = representative_id
    val hasAffiliateLink: Boolean get() = !affiliate_url.isNullOrEmpty()
}

// ── Global bar stats (public.bar_stats view) ─────────────────────────────────

/**
 * Aggregated, standardized scores for one canonical bar across all public logs —
 * the "global score" shown when a recommendation row is expanded. Detailed axis
 * averages stay null until enough logs carry detailed scores; [avg_rating] and
 * [times_logged] are always present. Decode-only; mirrors iOS `BarStats`.
 */
@Serializable
data class BarStats(
    val times_logged: Int = 0,
    val avg_rating: Double? = null,
    val avg_look: Double? = null,
    val avg_aroma: Double? = null,
    val avg_flavor: Double? = null,
    val avg_texture: Double? = null,
    val avg_finish: Double? = null,
)

/**
 * One row of the standardized catalog (`bar_stats`) for the moderator affiliate
 * picker: the canonical bar identity plus its community aggregates. Mirrors iOS
 * `StandardizedBar`.
 */
@Serializable
data class StandardizedBar(
    val brand: String = "",
    val name: String = "",
    val cacao: Int = 0,
    val origin: String? = null,
    val times_logged: Int = 0,
    val avg_rating: Double? = null,
    val avg_look: Double? = null,
    val avg_aroma: Double? = null,
    val avg_flavor: Double? = null,
    val avg_texture: Double? = null,
    val avg_finish: Double? = null,
) {
    val id: String get() = "$brand|$name|$cacao"
    val hasDetailedScores: Boolean
        get() = listOf(avg_look, avg_aroma, avg_flavor, avg_texture, avg_finish).any { it != null }
}

/** Sort options for the moderator's standardized-bar browser. Mirrors iOS `StandardizedBarSort`. */
enum class StandardizedBarSort(val label: String, val column: String, val ascending: Boolean) {
    REVIEWS("Most reviewed", "times_logged", false),
    RATING("Highest rated", "avg_rating", false),
    BRAND("Brand A–Z", "brand", true),
}

/**
 * A likely same-bar pair surfaced by `get_bar_merge_candidates` for moderator
 * review. [canon_brand] is the lower/btrim key (used to dismiss); [brand] and
 * [name_a]/[name_b] are display values (used to merge + render). Mirrors iOS
 * `MergeCandidate`.
 */
@Serializable
data class MergeCandidate(
    val canon_brand: String = "",
    val cacao: Int = 0,
    val brand: String = "",
    val name_a: String = "",
    val name_b: String = "",
    val logged_a: Int = 0,
    val logged_b: Int = 0,
    val rating_a: Double? = null,
    val rating_b: Double? = null,
) {
    val id: String get() = "$canon_brand|$cacao|$name_a|$name_b"
}

// ── Canonical-bar catalog (bar_aliases) ──────────────────────────────────────

/**
 * Raw `bar_aliases` row (approved entries only) — the decode shape behind
 * `DiscoverRepository.fetchBarAliases`. Callers fold these into [CanonicalMaps]:
 * `"normBrand|normName|cacao" -> CanonicalBar` and `normBrand -> canonicalBrand`.
 * All columns are non-null in the catalog, matching iOS `BarAliasRow`.
 */
@Serializable
data class BarAliasRow(
    val norm_brand: String,
    val norm_name: String,
    val cacao: Int,
    val canonical_brand: String,
    val canonical_name: String,
    val canonical_cacao: Int,
)

/**
 * Result of the moderator-only `standardize-brands` edge function. All fields are
 * optional — the function may return only a [message]. Mirrors iOS
 * `BrandStandardizeResult`.
 */
@Serializable
data class BrandStandardizeResult(
    val processed: Int? = null,
    val upserted: Int? = null,
    val message: String? = null,
)

/** A canonical bar identity from the `bar_aliases` catalog. */
data class CanonicalBar(val brand: String, val name: String, val cacao: Int)

/**
 * Canonical lookups loaded from `bar_aliases`:
 *   - [bars]:   "normBrand|normName|cacao" -> canonical bar
 *   - [brands]: normBrand -> canonical maker name
 * Empty maps mean "not loaded yet" — everything falls back to raw values.
 */
data class CanonicalMaps(
    val bars: Map<String, CanonicalBar> = emptyMap(),
    val brands: Map<String, String> = emptyMap(),
)

// ── Recommendation outputs ───────────────────────────────────────────────────

/** A community bar plus the human-readable reasons it was recommended.
 *  Empty [reasons] means cold-start (sorted by rating only). */
data class RecommendedBar(
    val entry: DBCommunityEntry,
    val reasons: List<String>,
) {
    val id: String get() = entry.id
}

/** A themed bucket of recommendations ("BECAUSE YOU LOVE 70% CACAO", etc.).
 *  [icon] carries the iOS SF Symbol name; the UI maps it to a Compose icon. */
data class RecommendationGroup(
    val title: String,
    val subtitle: String,
    val icon: String,
    val reason: String,
    val bars: List<RecommendedBar>,
    val id: String = UUID.randomUUID().toString(),
)

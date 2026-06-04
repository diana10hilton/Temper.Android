package com.dianahilton.temper.data.discover

import com.dianahilton.temper.data.model.CanonicalBar
import com.dianahilton.temper.data.model.CanonicalMaps
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.data.model.RecommendationGroup
import com.dianahilton.temper.data.model.RecommendedBar
import com.dianahilton.temper.data.stats.BarStatsCalculator
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Taste-profile recommender. Ported from iOS `Recommender` (DiscoverModels.swift).
 * Ranks public community bars against the signed-in user's logged taste and
 * slices them into editorial groups. Bars the user already logged are excluded
 * via a canonical (bar_aliases-resolved) dedup key, so spelling variants of the
 * same physical bar collapse together.
 */
object Recommender {
    /** Below this many logged bars we don't trust the taste profile and fall
     *  back to highest-rated public bars (cold start). */
    const val minBarsForPersonalization = 3

    /** Rank [candidates] against [userBars]; excludes bars the user logged. */
    fun rank(
        candidates: List<DBCommunityEntry>,
        userBars: List<ChocolateBar>,
        limit: Int = 10,
        maps: CanonicalMaps = CanonicalMaps(),
    ): List<RecommendedBar> {
        val triedKeys = userBars.map { barKey(it.brand, it.name, it.cacao, maps) }.toSet()
        val pool = candidates.filter { barKey(it.brand, it.name, it.cacao, maps) !in triedKeys }

        // Cold start: not enough data — sort by rating only.
        if (userBars.size < minBarsForPersonalization) {
            return pool.sortedByDescending { it.rating }
                .take(limit)
                .map { RecommendedBar(it, emptyList()) }
        }

        val favCacao = BarStatsCalculator.favCacao(userBars)
        val favOrigin = BarStatsCalculator.favOrigin(userBars)
        val topBrand = BarStatsCalculator.mostTriedBrand(userBars)?.name
        val topNotes = BarStatsCalculator.topTastingNotes(userBars, limit = 5).toSet()
        // Normalize once so case/whitespace variations in user-entered brand and
        // origin strings still match community entries.
        val favOriginNorm = favOrigin?.let { normalize(it) }
        val topBrandNorm = topBrand?.let { normalize(canonicalBrand(it, maps)) }

        val scored = pool.map { entry ->
            var s = entry.rating // base 0–10
            val reasons = mutableListOf<String>()

            if (favCacao != null && abs(entry.cacao - favCacao) <= 5) {
                s += 2.0
                reasons.add("${entry.cacao}% cacao matches your taste")
            }
            // favOriginNorm is non-null only when favOrigin is, so favOrigin is
            // smart-cast non-null in the body (iOS guards this with `let favOrigin`).
            if (favOriginNorm != null && favOriginNorm.isNotEmpty() &&
                normalize(entry.origin) == favOriginNorm
            ) {
                s += 2.0
                reasons.add("From $favOrigin — your favorite origin")
            }
            if (topBrandNorm != null && topBrandNorm.isNotEmpty() &&
                normalize(canonicalBrand(entry.brand, maps)) == topBrandNorm
            ) {
                s += 1.5
                reasons.add("You've explored $topBrand before")
            }
            val overlap = entry.tags.orEmpty().toSet().intersect(topNotes)
            if (overlap.isNotEmpty()) {
                s += overlap.size * 1.0
                val sample = overlap.sorted().take(2).joinToString(", ")
                reasons.add("Notes of $sample")
            }

            Triple(entry, s, reasons.toList())
        }

        return scored.sortedByDescending { it.second }
            .take(limit)
            .map { RecommendedBar(it.first, it.third) }
    }

    /** Wishlist match key: brand|name (normalized, cacao-independent). */
    fun key(brand: String, name: String): String = "${normalize(brand)}|${normalize(name)}"

    /** Dedup key resolved through the canonical catalog: brand|name|cacao. */
    fun barKey(brand: String, name: String, cacao: Int, maps: CanonicalMaps = CanonicalMaps()): String {
        val c = canonicalBar(brand, name, cacao, maps)
        return "${normalize(c.brand)}|${normalize(c.name)}|${c.cacao}"
    }

    /** Resolve raw (brand, name, cacao) to its canonical bar, else the raw values. */
    fun canonicalBar(brand: String, name: String, cacao: Int, maps: CanonicalMaps): CanonicalBar =
        maps.bars["${dbNorm(brand)}|${dbNorm(name)}|$cacao"] ?: CanonicalBar(brand, name, cacao)

    /** Resolve a raw brand to its canonical maker name, else the raw brand. */
    fun canonicalBrand(brand: String, maps: CanonicalMaps): String =
        maps.brands[dbNorm(brand)] ?: brand

    /** Mirror of the SQL `norm_brand`/`norm_name` generated columns:
     *  `lower(regexp_replace(trim(s), '[^a-zA-Z0-9 ]', '', 'g'))`. */
    fun dbNorm(s: String): String =
        s.trim().replace(Regex("[^A-Za-z0-9 ]"), "").lowercase()

    /**
     * Identity-matching normalizer: folds accents, lowercases, drops
     * apostrophes/quotes, flattens remaining punctuation & symbols to spaces,
     * and collapses whitespace. Examples that compare equal afterwards:
     *   "Tony's" / "Tonys"  ·  "Madagascar 70%" / "Madagascar, 70"
     *   "Caraïbe" / "Caraibe"  ·  "Sea-Salt" / "Sea Salt"
     */
    fun normalize(s: String): String {
        val deaccented = Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return deaccented
            .lowercase()
            .replace(Regex("[\"'’]"), "")
            .replace(Regex("[\\p{P}\\p{S}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Slice the recommendation pool into editorial groups (cacao, origin, maker,
     * similar notes) so the UI can render a magazine-style layout. Each candidate
     * appears in at most one group — once placed it's removed from the pool for
     * subsequent groups.
     */
    fun groupedRecommendations(
        candidates: List<DBCommunityEntry>,
        userBars: List<ChocolateBar>,
        perGroup: Int = 3,
        maps: CanonicalMaps = CanonicalMaps(),
    ): List<RecommendationGroup> {
        val triedKeys = userBars.map { barKey(it.brand, it.name, it.cacao, maps) }.toSet()
        val pool = candidates.filter { barKey(it.brand, it.name, it.cacao, maps) !in triedKeys }

        // Below the personalization threshold, categorisation isn't meaningful —
        // the caller falls back to the cold-start CTA.
        if (userBars.size < minBarsForPersonalization) return emptyList()

        val favCacao = BarStatsCalculator.favCacao(userBars)
        val favOrigin = BarStatsCalculator.favOrigin(userBars)
        val topBrand = BarStatsCalculator.mostTriedBrand(userBars)?.name
        val topNotes = BarStatsCalculator.topTastingNotes(userBars, limit = 5).toSet()

        val used = mutableSetOf<String>()
        val groups = mutableListOf<RecommendationGroup>()

        // ── Group 1: favourite cacao % ───────────────────────────────────────
        if (favCacao != null) {
            val matches = pool
                .filter { it.id !in used && abs(it.cacao - favCacao) <= 3 }
                .sortedByDescending { it.rating }
                .take(perGroup)
            // Show the section even with a single match — a lone "in your sweet
            // spot" pick is still useful.
            if (matches.isNotEmpty()) {
                val reason = "because you love $favCacao% cacao"
                val bars = matches.map { RecommendedBar(it, listOf(reason)) }
                groups.add(
                    RecommendationGroup(
                        title = "BECAUSE YOU LOVE $favCacao% CACAO",
                        subtitle = "Bars in your sweet spot",
                        icon = "drop.fill",
                        reason = reason,
                        bars = bars,
                    )
                )
                used.addAll(bars.map { it.id })
            }
        }

        // ── Group 2: favourite origin ────────────────────────────────────────
        if (favOrigin != null && favOrigin.isNotEmpty()) {
            val originNorm = normalize(favOrigin)
            val matches = pool
                .filter { it.id !in used && normalize(it.origin) == originNorm }
                .sortedByDescending { it.rating }
                .take(perGroup)
            if (matches.isNotEmpty()) {
                val reason = "from $favOrigin — your top origin"
                val bars = matches.map { RecommendedBar(it, listOf(reason)) }
                val userOriginBars = userBars.filter { normalize(it.origin) == originNorm }
                val userOriginAvg = if (userOriginBars.isEmpty()) 0.0
                else userOriginBars.sumOf { it.rating } / userOriginBars.size
                val subtitle = if (userOriginAvg > 0)
                    "$favOrigin is your highest-rated region (avg ${String.format(Locale.US, "%.1f", userOriginAvg)})"
                else "From your top region"
                groups.add(
                    RecommendationGroup(
                        title = "FROM YOUR TOP ORIGINS",
                        subtitle = subtitle,
                        icon = "mappin.and.ellipse",
                        reason = reason,
                        bars = bars,
                    )
                )
                used.addAll(bars.map { it.id })
            }
        }

        // ── Group 3: most-tried maker ────────────────────────────────────────
        if (topBrand != null && topBrand.isNotEmpty()) {
            val brandNorm = normalize(canonicalBrand(topBrand, maps))
            val matches = pool
                .filter { it.id !in used && normalize(canonicalBrand(it.brand, maps)) == brandNorm }
                .sortedByDescending { it.rating }
                .take(perGroup)
            if (matches.isNotEmpty()) {
                val reason = "new from $topBrand"
                val bars = matches.map { RecommendedBar(it, listOf(reason)) }
                groups.add(
                    RecommendationGroup(
                        title = "MAKERS YOU'VE EXPLORED",
                        subtitle = "More from $topBrand",
                        icon = "sparkles",
                        reason = reason,
                        bars = bars,
                    )
                )
                used.addAll(bars.map { it.id })
            }
        }

        // ── Group 4: tag overlap with top tasting notes ──────────────────────
        if (topNotes.isNotEmpty()) {
            val scored = pool
                .filter { it.id !in used }
                .mapNotNull { entry ->
                    val overlap = entry.tags.orEmpty().toSet().intersect(topNotes).size
                    if (overlap > 0) entry to overlap else null
                }
                .sortedWith(
                    compareByDescending<Pair<DBCommunityEntry, Int>> { it.second }
                        .thenByDescending { it.first.rating }
                )
                .take(perGroup)
            if (scored.size >= 2) {
                val reason = "similar to bars you rated highly"
                val bars = scored.map { RecommendedBar(it.first, listOf(reason)) }
                groups.add(
                    RecommendationGroup(
                        title = "SIMILAR TO BARS YOU LOVE",
                        subtitle = "Matching your top tasting notes",
                        icon = "star.fill",
                        reason = reason,
                        bars = bars,
                    )
                )
            }
        }

        return groups
    }
}

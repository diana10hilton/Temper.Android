package com.dianahilton.temper.data.discover

import com.dianahilton.temper.data.model.CanonicalBar
import com.dianahilton.temper.data.model.CanonicalMaps
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.data.model.RecommendationGroup
import com.dianahilton.temper.data.model.RecommendedBar
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.data.stats.BarStatsCalculator
import java.text.Normalizer
import java.time.LocalDate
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
     * A month-stable counter that advances by one each calendar month
     * (`year*12 + month`). Rotates the per-category pick monthly so Discover stays
     * fresh between months even when the user logs nothing new — and stable within
     * a month. Mirrors iOS `Recommender.monthSeed`.
     */
    fun monthSeed(now: LocalDate = LocalDate.now()): Int = now.year * 12 + now.monthValue

    /**
     * Pick ONE bar from a category's matches (already sorted best-first), rotating
     * monthly among the top [rotationPool] so the suggestion refreshes each month
     * without dropping to low-rated bars. Returns null if empty. Mirrors iOS
     * `Recommender.monthlyPick`.
     */
    fun monthlyPick(sortedMatches: List<DBCommunityEntry>, seed: Int, rotationPool: Int = 6): DBCommunityEntry? {
        if (sortedMatches.isEmpty()) return null
        val pool = sortedMatches.take(rotationPool)
        return pool[((seed % pool.size) + pool.size) % pool.size]
    }

    /**
     * Collapse raw community posts to one representative per CANONICAL bar, so
     * recommendations are drawn from the standardized catalog — each physical bar
     * appears at most once instead of once per person who logged it. The
     * representative carries the bar's MEAN rating across the pooled posts and the
     * UNION of their tasting-note tags, and shows the canonical identity (not
     * whichever variant spelling the representative happened to use). Caller order
     * (recency) is preserved. Mirrors iOS `Recommender.collapseToCanonical`.
     */
    fun collapseToCanonical(candidates: List<DBCommunityEntry>, maps: CanonicalMaps): List<DBCommunityEntry> {
        val groups = LinkedHashMap<String, MutableList<DBCommunityEntry>>()
        for (e in candidates) {
            val key = barKey(e.brand, e.name, e.cacao, maps)
            groups.getOrPut(key) { mutableListOf() }.add(e)
        }
        return groups.values.map { posts ->
            // Representative = highest-rated post (stable id, best photo/data).
            val rep = posts.maxByOrNull { it.rating } ?: posts[0]
            val canon = canonicalBar(rep.brand, rep.name, rep.cacao, maps)
            val unionTags = posts.flatMap { it.tags.orEmpty() }.toSet().toList()
            rep.copy(
                brand = canon.brand,
                name = canon.name,
                cacao = canon.cacao,
                rating = posts.sumOf { it.rating } / posts.size,
                tags = if (unionTags.isNotEmpty()) unionTags else rep.tags,
            )
        }
    }

    /**
     * Slice the recommendation pool into themed categories (cacao, origin, maker,
     * similar notes) and surface ONE bar per category. Draws from the standardized
     * catalog ([collapseToCanonical]), excludes any bar the user has already logged
     * OR wishlisted, and the per-category pick rotates each month (see [monthlyPick]).
     * Each canonical bar appears in at most one category. Mirrors iOS
     * `Recommender.groupedRecommendations`.
     */
    fun groupedRecommendations(
        candidates: List<DBCommunityEntry>,
        userBars: List<ChocolateBar>,
        wishlist: List<WishlistItem> = emptyList(),
        maps: CanonicalMaps = CanonicalMaps(),
        now: LocalDate = LocalDate.now(),
    ): List<RecommendationGroup> {
        // Bars the user has already logged OR wishlisted — never recommend back.
        val excluded = (
            userBars.map { barKey(it.brand, it.name, it.cacao, maps) } +
                wishlist.map { barKey(it.brand, it.name, it.cacao, maps) }
            ).toSet()
        // Draw from the STANDARDIZED catalog: collapse duplicate posts of the same
        // canonical bar into one candidate, then drop tried/wishlisted.
        val pool = collapseToCanonical(candidates, maps)
            .filter { barKey(it.brand, it.name, it.cacao, maps) !in excluded }

        // Below the personalization threshold, categorisation isn't meaningful —
        // the caller falls back to the cold-start CTA.
        if (userBars.size < minBarsForPersonalization) return emptyList()

        val favCacao = BarStatsCalculator.favCacao(userBars)
        val favOrigin = BarStatsCalculator.favOrigin(userBars)
        val topBrand = BarStatsCalculator.mostTriedBrand(userBars)?.name
        val topNotes = BarStatsCalculator.topTastingNotes(userBars, limit = 5).toSet()
        val seed = monthSeed(now)

        val used = mutableSetOf<String>()
        val groups = mutableListOf<RecommendationGroup>()

        // ── Category 1: favourite cacao % ────────────────────────────────────
        if (favCacao != null) {
            val matches = pool
                .filter { it.id !in used && abs(it.cacao - favCacao) <= 3 }
                .sortedByDescending { it.rating }
            monthlyPick(matches, seed)?.let { pick ->
                val reason = "because you love $favCacao% cacao"
                groups.add(
                    RecommendationGroup(
                        title = "BECAUSE YOU LOVE $favCacao% CACAO",
                        subtitle = "Bars in your sweet spot",
                        icon = "drop.fill",
                        reason = reason,
                        bars = listOf(RecommendedBar(pick, listOf(reason))),
                    )
                )
                used.add(pick.id)
            }
        }

        // ── Category 2: favourite origin ─────────────────────────────────────
        if (favOrigin != null && favOrigin.isNotEmpty()) {
            val originNorm = normalize(favOrigin)
            val matches = pool
                .filter { it.id !in used && normalize(it.origin) == originNorm }
                .sortedByDescending { it.rating }
            monthlyPick(matches, seed)?.let { pick ->
                val reason = "from $favOrigin — your top origin"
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
                        bars = listOf(RecommendedBar(pick, listOf(reason))),
                    )
                )
                used.add(pick.id)
            }
        }

        // ── Category 3: most-tried maker ─────────────────────────────────────
        if (topBrand != null && topBrand.isNotEmpty()) {
            val brandNorm = normalize(canonicalBrand(topBrand, maps))
            val matches = pool
                .filter { it.id !in used && normalize(canonicalBrand(it.brand, maps)) == brandNorm }
                .sortedByDescending { it.rating }
            monthlyPick(matches, seed)?.let { pick ->
                val reason = "new from $topBrand"
                groups.add(
                    RecommendationGroup(
                        title = "MAKERS YOU'VE EXPLORED",
                        subtitle = "More from $topBrand",
                        icon = "sparkles",
                        reason = reason,
                        bars = listOf(RecommendedBar(pick, listOf(reason))),
                    )
                )
                used.add(pick.id)
            }
        }

        // ── Category 4: tag overlap with top tasting notes ───────────────────
        if (topNotes.isNotEmpty()) {
            val noteMatches = pool
                .filter { it.id !in used }
                .mapNotNull { entry ->
                    val overlap = entry.tags.orEmpty().toSet().intersect(topNotes).size
                    if (overlap > 0) entry to overlap else null
                }
                .sortedWith(
                    compareByDescending<Pair<DBCommunityEntry, Int>> { it.second }
                        .thenByDescending { it.first.rating }
                )
                .map { it.first }
            monthlyPick(noteMatches, seed)?.let { pick ->
                val reason = "similar to bars you rated highly"
                groups.add(
                    RecommendationGroup(
                        title = "SIMILAR TO BARS YOU LOVE",
                        subtitle = "Matching your top tasting notes",
                        icon = "star.fill",
                        reason = reason,
                        bars = listOf(RecommendedBar(pick, listOf(reason))),
                    )
                )
                used.add(pick.id)
            }
        }

        return groups
    }
}

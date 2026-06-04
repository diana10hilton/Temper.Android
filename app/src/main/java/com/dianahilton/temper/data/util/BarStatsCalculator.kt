package com.dianahilton.temper.data.util

import com.dianahilton.temper.data.model.BarStatsSource
import com.dianahilton.temper.data.model.ChocolateBar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Brand + how many of the user's bars carry it. Mirrors the iOS `(name:count:)`
 *  tuple returned by [BarStatsCalculator.mostTriedBrand]. */
data class BrandCount(val name: String, val count: Int)

/**
 * Pure derivation of the profile-header stats, ported verbatim from the iOS
 * `BarStatsCalculator` enum (Models.swift). Operates over any [BarStatsSource], so
 * the same code serves both [com.dianahilton.temper.data.model.ChocolateBar] and
 * (later) the community feed — Kotlin's covariant `List<out E>` lets a
 * `List<ChocolateBar>` pass where `List<BarStatsSource>` is expected.
 *
 * The deterministic tiebreakers matter: Postgres/Kotlin map iteration order isn't
 * stable, so without them the displayed "favorite" could flip between launches.
 * Each `maxWithOrNull`/`sortedWith` comparator below reproduces the exact Swift
 * `max(by:)`/`sorted(by:)` predicate:
 *   • Swift `max { a,b in … a < b }` returns the element no other is greater than,
 *     so `compareBy { value }` (ascending) + `maxWith` picks the greatest value.
 *   • A `.thenBy { key }` tiebreak makes `maxWith` prefer the *larger* key on a
 *     value tie; `.thenByDescending { key }` makes it prefer the *smaller* key.
 */
object BarStatsCalculator {

    /** Highest-average-rated cacao %. Tie → the higher cacao percentage. */
    fun favCacao(bars: List<BarStatsSource>): Int? {
        val withCacao = bars.filter { it.cacao > 0 }
        if (withCacao.isEmpty()) return null
        val avgByPct = withCacao.groupBy { it.cacao }
            .mapValues { (_, group) -> group.sumOf { it.rating } / group.size }
        return avgByPct.entries
            .maxWithOrNull(compareBy<Map.Entry<Int, Double>> { it.value }.thenBy { it.key })
            ?.key
    }

    /** Highest-average-rated origin. Tie → the lexicographically-smaller origin. */
    fun favOrigin(bars: List<BarStatsSource>): String? {
        val withOrigin = bars.filter { it.origin.isNotEmpty() }
        if (withOrigin.isEmpty()) return null
        val avgByOrigin = withOrigin.groupBy { it.origin }
            .mapValues { (_, group) -> group.sumOf { it.rating } / group.size }
        return avgByOrigin.entries
            .maxWithOrNull(compareBy<Map.Entry<String, Double>> { it.value }.thenByDescending { it.key })
            ?.key
    }

    /** Up to [limit] highest-average-rated tasting notes. Tie → smaller note name. */
    fun topTastingNotes(bars: List<BarStatsSource>, limit: Int = 3): List<String> {
        val ratingsByTag = LinkedHashMap<String, MutableList<Double>>()
        for (bar in bars) for (tag in bar.statsTags) {
            ratingsByTag.getOrPut(tag) { mutableListOf() }.add(bar.rating)
        }
        if (ratingsByTag.isEmpty()) return emptyList()
        return ratingsByTag
            .map { (tag, ratings) -> tag to ratings.average() }
            .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first })
            .take(limit)
            .map { it.first }
    }

    /** The most-logged brand and its count. Tie → higher avg rating, then smaller name. */
    fun mostTriedBrand(bars: List<BarStatsSource>): BrandCount? {
        val withBrand = bars.filter { it.brand.isNotEmpty() }
        if (withBrand.isEmpty()) return null
        data class Ranked(val name: String, val count: Int, val avg: Double)
        val ranked = withBrand.groupBy { it.brand }.map { (name, group) ->
            Ranked(name, group.size, group.sumOf { it.rating } / group.size)
        }
        val top = ranked.maxWithOrNull(
            compareBy<Ranked> { it.count }.thenBy { it.avg }.thenByDescending { it.name }
        ) ?: return null
        return BrandCount(top.name, top.count)
    }

    /** Highest-average-rated brand. Tie → the lexicographically-smaller brand. */
    fun topRatedBrand(bars: List<BarStatsSource>): String? {
        val withBrand = bars.filter { it.brand.isNotEmpty() }
        if (withBrand.isEmpty()) return null
        val avgByBrand = withBrand.groupBy { it.brand }
            .mapValues { (_, group) -> group.sumOf { it.rating } / group.size }
        return avgByBrand.entries
            .maxWithOrNull(compareBy<Map.Entry<String, Double>> { it.value }.thenByDescending { it.key })
            ?.key
    }

    /** Whole days since the user's most recent logged bar, or null if none logged.
     *  Compares calendar days (start-of-day to start-of-day), like iOS's
     *  `Calendar.dateComponents([.day], …)`, clamped at 0. */
    fun daysSinceLastTasting(bars: List<BarStatsSource>): Int? {
        var mostRecent: Instant? = null
        for (bar in bars) {
            val iso = bar.statsDateISO
            if (iso.isNullOrEmpty()) continue
            val date = parseISO(iso) ?: continue
            if (mostRecent == null || date.isAfter(mostRecent)) mostRecent = date
        }
        val last = mostRecent ?: return null
        val zone = ZoneId.systemDefault()
        val days = ChronoUnit.DAYS.between(
            last.atZone(zone).toLocalDate(),
            LocalDate.now(zone),
        )
        return maxOf(0L, days).toInt()
    }

    /** "3 days" / "2 weeks" / "—". `< 7` days renders in days; otherwise whole weeks. */
    fun formatTimeSinceLastTasting(days: Int?): String {
        if (days == null) return "—"
        if (days < 7) return "$days day${if (days == 1) "" else "s"}"
        val weeks = days / 7
        return "$weeks week${if (weeks == 1) "" else "s"}"
    }

    /** Bars ranked highest-rated first; ties broken by name ascending. Generic so
     *  the concrete element type is preserved for the caller's list rendering. */
    fun <T : BarStatsSource> topBars(bars: List<T>): List<T> =
        bars.sortedWith(compareByDescending<T> { it.rating }.thenBy { it.name })

    // ── Timeline / score / origins (home charts) ─────────────────────────────
    //
    // These are inline in iOS `DataManager.computeStats` / `monthCounts`, not in the
    // Swift `BarStatsCalculator`, but they're pure derivations so they belong here.
    // The timeline keys off the *tasting* date (`ChocolateBar.date`, "yyyy-MM-dd"),
    // which only the concrete bar exposes — unlike the rating/origin tallies, which
    // work over any [BarStatsSource].

    /** Three-letter month labels in calendar order, matching iOS `monthOrder`. */
    val MONTH_ORDER = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    /** Count of bars tasted per year (keyed by the 4-digit year prefix of `date`).
     *  Non-numeric / malformed year prefixes are skipped, like iOS. */
    fun timelineByYear(bars: List<ChocolateBar>): Map<String, Int> {
        val result = LinkedHashMap<String, Int>()
        for (bar in bars) {
            val year = bar.date.take(4)
            if (year.length == 4 && year.toIntOrNull() != null) {
                result[year] = (result[year] ?: 0) + 1
            }
        }
        return result
    }

    /** Per-month counts for one [year], always a full Jan→Dec map (zeros included)
     *  so the month chart has a fixed 12-bar axis. Mirrors iOS `monthCounts(year:)`. */
    fun monthCounts(bars: List<ChocolateBar>, year: String): Map<String, Int> {
        val result = LinkedHashMap<String, Int>().apply { MONTH_ORDER.forEach { put(it, 0) } }
        for (bar in bars) {
            if (!bar.date.startsWith(year)) continue
            val parts = bar.date.split("-")
            if (parts.size >= 2) {
                val month = parts[1].toIntOrNull()
                if (month != null && month in 1..12) {
                    val key = MONTH_ORDER[month - 1]
                    result[key] = (result[key] ?: 0) + 1
                }
            }
        }
        return result
    }

    /** Histogram of ratings bucketed by floor — "8" holds 8.0–8.9, "10" only 10.0.
     *  Must stay in sync with the `.score` filter (which also floors). */
    fun scoreDistribution(bars: List<BarStatsSource>): Map<Int, Int> {
        val result = LinkedHashMap<Int, Int>()
        for (bar in bars) {
            val bucket = bar.rating.toInt() // truncates toward zero == floor for 0..10
            result[bucket] = (result[bucket] ?: 0) + 1
        }
        return result
    }

    /** Distinct non-empty origins, sorted — the "N countries" tally + map pins. */
    fun uniqueOrigins(bars: List<BarStatsSource>): List<String> =
        bars.map { it.origin }.filter { it.isNotEmpty() }.distinct().sorted()
}

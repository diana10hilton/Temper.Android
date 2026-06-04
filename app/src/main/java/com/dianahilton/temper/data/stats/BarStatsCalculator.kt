package com.dianahilton.temper.data.stats

import com.dianahilton.temper.data.model.BarStatsSource
import com.dianahilton.temper.data.util.parseISO
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Most-tried brand result: the maker name plus how many of the user's bars
 *  are from it. Mirrors the iOS `(name:, count:)` tuple. */
data class BrandCount(val name: String, val count: Int)

/**
 * Pure taste-profile stats over any [BarStatsSource] collection, so it works
 * for both the user's [com.dianahilton.temper.data.model.ChocolateBar]s and
 * community [com.dianahilton.temper.data.model.DBCommunityEntry]s. Ported from
 * iOS `BarStatsCalculator` (Models.swift) — including the exact tie-break rules,
 * which keep the user-facing "favorite X" deterministic across launches (neither
 * Swift `Dictionary` nor Kotlin `Map` iteration order is stable, so every
 * ranking needs an explicit tiebreaker).
 */
object BarStatsCalculator {

    /** Cacao % with the highest average rating; ties → the higher %. */
    fun favCacao(bars: Collection<BarStatsSource>): Int? {
        val withCacao = bars.filter { it.cacao > 0 }
        if (withCacao.isEmpty()) return null
        val avgByPct = withCacao.groupBy { it.cacao }
            .mapValues { (_, g) -> g.sumOf { it.rating } / g.size }
        return avgByPct.entries.maxWithOrNull(
            compareBy<Map.Entry<Int, Double>> { it.value }.thenBy { it.key }
        )?.key
    }

    /** Origin with the highest average rating; ties → lexicographically smaller. */
    fun favOrigin(bars: Collection<BarStatsSource>): String? {
        val withOrigin = bars.filter { it.origin.isNotEmpty() }
        if (withOrigin.isEmpty()) return null
        val avgByOrigin = withOrigin.groupBy { it.origin }
            .mapValues { (_, g) -> g.sumOf { it.rating } / g.size }
        return avgByOrigin.entries.maxWithOrNull(
            compareBy<Map.Entry<String, Double>> { it.value }.thenByDescending { it.key }
        )?.key
    }

    /** Up to [limit] tags by average rating (desc); ties → tag name asc. */
    fun topTastingNotes(bars: Collection<BarStatsSource>, limit: Int = 3): List<String> {
        val ratingsByTag = HashMap<String, MutableList<Double>>()
        for (bar in bars) for (tag in bar.statsTags) {
            ratingsByTag.getOrPut(tag) { mutableListOf() }.add(bar.rating)
        }
        if (ratingsByTag.isEmpty()) return emptyList()
        val avgByTag = ratingsByTag.mapValues { (_, v) -> v.sum() / v.size }
        return avgByTag.entries
            .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }
    }

    /** Brand with the most logged bars; ties → higher avg rating, then smaller name. */
    fun mostTriedBrand(bars: Collection<BarStatsSource>): BrandCount? {
        val withBrand = bars.filter { it.brand.isNotEmpty() }
        if (withBrand.isEmpty()) return null
        val ranked = withBrand.groupBy { it.brand }.map { (name, group) ->
            Triple(name, group.size, group.sumOf { it.rating } / group.size)
        }
        val top = ranked.maxWithOrNull(
            compareBy<Triple<String, Int, Double>> { it.second }
                .thenBy { it.third }
                .thenByDescending { it.first }
        ) ?: return null
        return BrandCount(top.first, top.second)
    }

    /** Brand with the highest average rating; ties → lexicographically smaller. */
    fun topRatedBrand(bars: Collection<BarStatsSource>): String? {
        val withBrand = bars.filter { it.brand.isNotEmpty() }
        if (withBrand.isEmpty()) return null
        val avgByBrand = withBrand.groupBy { it.brand }
            .mapValues { (_, g) -> g.sumOf { it.rating } / g.size }
        return avgByBrand.entries.maxWithOrNull(
            compareBy<Map.Entry<String, Double>> { it.value }.thenByDescending { it.key }
        )?.key
    }

    /** Whole days since the user's most recent logged bar (local zone), or null. */
    fun daysSinceLastTasting(bars: Collection<BarStatsSource>): Int? {
        var mostRecent: Instant? = null
        for (bar in bars) {
            val iso = bar.statsDateISO
            if (iso.isNullOrEmpty()) continue
            val date = parseISO(iso) ?: continue
            val current = mostRecent
            if (current == null || date.isAfter(current)) mostRecent = date
        }
        val last = mostRecent ?: return null
        val zone = ZoneId.systemDefault()
        val days = ChronoUnit.DAYS.between(last.atZone(zone).toLocalDate(), LocalDate.now(zone))
        return maxOf(0L, days).toInt()
    }

    /** "3 days" / "2 weeks" / "—". `< 7` days renders in days; otherwise whole weeks. */
    fun formatTimeSinceLastTasting(days: Int?): String {
        if (days == null) return "—"
        if (days < 7) return "$days day${if (days == 1) "" else "s"}"
        val weeks = days / 7
        return "$weeks week${if (weeks == 1) "" else "s"}"
    }
}

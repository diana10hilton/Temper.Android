package com.dianahilton.temper.data.util

import kotlin.math.roundToInt

/**
 * The weighted "overall" rating derived from the five detailed scores, ported
 * verbatim from iOS `computeOverallRating` (AddBarView.swift, lines 1417-1431).
 *
 * Each axis contributes by a fixed weight (look 10, aroma 15, flavor 35,
 * texture 30, finish 10 — summing to 100). The arithmetic is done in integer
 * tenths so the result is deterministic and matches iOS exactly: each score is
 * rounded to the nearest 0.1, scaled to an int, multiplied by its weight, then
 * the weighted sum is rounded back to a single decimal place.
 *
 * Example: all fives → every `tenths` is 50, weighted = 50*100 = 5000,
 * roundedTenths = (5000+50)/100 = 50, result = 5.0.
 */
fun computeOverallRating(
    look: Double,
    aroma: Double,
    flavor: Double,
    texture: Double,
    finish: Double,
): Double {
    fun tenths(v: Double): Int = (v * 10).roundToInt()
    val weighted =
        tenths(look) * 10 +
            tenths(aroma) * 15 +
            tenths(flavor) * 35 +
            tenths(texture) * 30 +
            tenths(finish) * 10
    val roundedTenths = (weighted + 50) / 100 // integer division, round-half-up
    return roundedTenths / 10.0
}

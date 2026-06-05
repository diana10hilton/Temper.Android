package com.dianahilton.temper

import com.dianahilton.temper.data.util.computeOverallRating
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Locks the weighted-overall computation, ported from iOS `ScoringTests`. Pins the
 * .x5 rounding boundary that exposed the "off by 0.1" bug (float drift made the naive
 * `(raw*10).rounded()` fall the wrong way).
 */
class ScoringTest {
    private val eps = 0.0001

    @Test fun allZeroIsZero() =
        assertEquals(0.0, computeOverallRating(0.0, 0.0, 0.0, 0.0, 0.0), eps)

    @Test fun allTenIsTen() =
        assertEquals(10.0, computeOverallRating(10.0, 10.0, 10.0, 10.0, 10.0), eps)

    @Test fun uniformScorePassesThrough() {
        // Weights sum to 100%, so a uniform score returns itself.
        assertEquals(7.0, computeOverallRating(7.0, 7.0, 7.0, 7.0, 7.0), eps)
        assertEquals(7.1, computeOverallRating(7.1, 7.1, 7.1, 7.1, 7.1), eps)
    }

    @Test fun weightingIsCorrect() {
        assertEquals(3.5, computeOverallRating(0.0, 0.0, 10.0, 0.0, 0.0), eps) // flavor 35%
        assertEquals(3.0, computeOverallRating(0.0, 0.0, 0.0, 10.0, 0.0), eps) // texture 30%
        assertEquals(1.0, computeOverallRating(10.0, 0.0, 0.0, 0.0, 0.0), eps) // look 10%
    }

    @Test fun roundsHalfUpAtPointX5Boundary() {
        // weighted 7350 → 7.35 → rounds UP to 7.4 (the reported bug produced 7.3).
        assertEquals(7.4, computeOverallRating(8.0, 7.0, 7.0, 7.0, 9.5), eps)
        // weighted 7250 → 7.25 → 7.3 (half up).
        assertEquals(7.3, computeOverallRating(7.0, 7.0, 7.0, 7.0, 9.5), eps)
    }

    @Test fun honorsTenthIncrementInputs() {
        // 63*10 + 72*15 + 81*35 + 54*30 + 90*10 = 7065 → 7.065 → 7.1
        val r = computeOverallRating(6.3, 7.2, 8.1, 5.4, 9.0)
        assertEquals(7.1, r, eps)
        // Result is always a clean multiple of 0.1.
        assertEquals(Math.round(r * 10).toDouble(), r * 10, eps)
    }
}

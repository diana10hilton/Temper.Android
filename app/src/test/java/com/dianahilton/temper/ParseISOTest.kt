package com.dianahilton.temper

import com.dianahilton.temper.data.util.parseISO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Pins date parsing across the Supabase / Postgres `timestamptz` variants we see in
 * production. Ported from iOS `ParseISOTests`. Postgres emits up to 6 fractional
 * digits; several features ("seen" timestamp, "days since last tasting", feed cursors)
 * silently degrade to null if parseISO can't handle them.
 */
class ParseISOTest {

    @Test fun parsesNoFractional() = assertNotNull(parseISO("2026-05-19T10:30:00+00:00"))

    @Test fun parsesZuluNoFractional() = assertNotNull(parseISO("2026-05-19T10:30:00Z"))

    @Test fun parsesMillisecondPrecision() = assertNotNull(parseISO("2026-05-19T10:30:00.123Z"))

    @Test fun parsesMicrosecondPrecision() =
        assertNotNull(parseISO("2026-05-19T10:30:00.123456+00:00"))

    @Test fun parsesMicrosecondZulu() = assertNotNull(parseISO("2026-05-19T10:30:00.123456Z"))

    @Test fun parsesNonStandardSubsecondDigits() {
        for (digits in 1..6) {
            val frac = "1".repeat(digits)
            assertNotNull("$digits-digit fractional must parse", parseISO("2026-05-19T10:30:00.$frac+00:00"))
        }
    }

    @Test fun parsedMicrosecondIsConsistent() {
        val s = "2026-05-19T10:30:00.123456+00:00"
        assertEquals(parseISO(s), parseISO(s))
        assertNotNull(parseISO(s))
    }

    @Test fun rejectsGarbage() {
        assertNull(parseISO(""))
        assertNull(parseISO("not a date"))
        assertNull(parseISO("2026/05/19"))
    }

    @Test fun seenTimestampRoundtrip() {
        // Mirrors markNotificationsSeen: parse a Postgres microsecond timestamp, re-emit
        // it with an ISO writer, re-parse. Drift must be sub-millisecond or the "seen"
        // marker stays below the latest item and the badge never clears.
        val incoming = "2026-05-19T10:30:00.123456+00:00"
        val parsed = parseISO(incoming)!!
        val written = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(parsed.atOffset(ZoneOffset.UTC))
        val reread = parseISO(written)!!
        assertTrue(Math.abs(parsed.toEpochMilli() - reread.toEpochMilli()) < 1)
    }
}

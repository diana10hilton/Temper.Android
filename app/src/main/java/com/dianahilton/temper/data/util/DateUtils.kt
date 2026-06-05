package com.dianahilton.temper.data.util

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Lenient ISO-8601 timestamp parser. Ported from iOS `parseISO` (Theme.swift)
 * and pinned by `ParseISOTests`.
 *
 * Supabase/Postgres `timestamptz` emits an RFC-3339 string with a `T`
 * separator, an offset (`+00:00` or `Z`), and 0–6 fractional-second digits.
 * iOS had to special-case fractional precision because
 * `ISO8601DateFormatter.withFractionalSeconds` accepts exactly 3 digits;
 * `java.time`'s [DateTimeFormatter.ISO_OFFSET_DATE_TIME] natively accepts 0–9
 * fractional digits plus `Z`/offset, so the iOS four-step fallback collapses to
 * a single parse. Returns null for input without a valid offset (matching the
 * iOS parser, which requires an internet-date-time zone) or for garbage.
 */
fun parseISO(iso: String): Instant? =
    try {
        OffsetDateTime.parse(iso, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant()
    } catch (_: Exception) {
        null
    }

private val MONTHS_ABBR =
    listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/**
 * Format a stored tasting date for display. Ported from iOS `BarDetailView.prettyDate`,
 * which parses the `date_tried` column (not an ISO timestamp): a full "yyyy-MM-dd"
 * becomes "Mon D, YYYY" and a legacy "yyyy-MM" becomes "Mon YYYY". The day is validated
 * against the Gregorian calendar (via [LocalDate.of], which rejects Feb 31 etc.) so
 * imported/seed data can't render a date that doesn't exist; anything unparseable is
 * returned verbatim, matching iOS's `return d` fallback.
 */
fun prettyTastedDate(date: String): String {
    val parts = date.split("-")
    if (parts.size < 2) return date
    val year = parts[0].toIntOrNull() ?: return date
    val month = parts[1].toIntOrNull() ?: return date
    if (month !in 1..12) return date
    if (parts.size >= 3) {
        val day = parts[2].toIntOrNull()
        if (day != null && isValidGregorianDate(year, month, day)) {
            return "${MONTHS_ABBR[month - 1]} $day, ${parts[0]}"
        }
    }
    return "${MONTHS_ABBR[month - 1]} ${parts[0]}"
}

private fun isValidGregorianDate(year: Int, month: Int, day: Int): Boolean =
    try {
        LocalDate.of(year, month, day)
        true
    } catch (_: DateTimeException) {
        false
    }

private val mediumDateTimeFmt: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.US)

/**
 * Format an ISO-8601 timestamp (e.g. a row's `created_at`) as a medium date + short
 * time in the device's zone — the "Logged …" line on the bar detail. Ported from iOS
 * `prettyTimestamp` (Theme.swift), which uses `dateStyle .medium`, `timeStyle .short`.
 * Returns "—" for null/blank/unparseable input, exactly like iOS.
 */
fun prettyTimestamp(iso: String?): String {
    if (iso.isNullOrEmpty()) return "—"
    val instant = parseISO(iso) ?: return "—"
    return mediumDateTimeFmt.format(instant.atZone(ZoneId.systemDefault()))
}

/**
 * Short relative-time label ("now", "5m", "3h", "2d", "1w") for a comment timestamp.
 * Ported from iOS `CommentRow.relativeTime`: thresholds at minute/hour/day/week with
 * integer truncation. Returns "" for null/unparseable input, exactly like iOS (which
 * returns "" when `parseISO` fails). Sub-minute and future timestamps read as "now".
 */
fun relativeShort(iso: String): String {
    val instant = parseISO(iso) ?: return ""
    val seconds = Instant.now().epochSecond - instant.epochSecond
    return when {
        seconds < 60 -> "now"
        seconds < 3600 -> "${seconds / 60}m"
        seconds < 86400 -> "${seconds / 3600}h"
        seconds < 604800 -> "${seconds / 86400}d"
        else -> "${seconds / 604800}w"
    }
}

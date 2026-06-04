package com.dianahilton.temper.data.util

/**
 * Strict canonical-UUID check, matching Swift's `UUID(uuidString:)` (the 8-4-4-4-12
 * hex form). Java's `UUID.fromString` is lenient — it accepts short groups like
 * "1-1-1-1-1" — so we validate with a regex instead to keep parity with the iOS
 * call sites that branch on "is this string a UUID" (garbage-name detection, feed
 * cursor parsing).
 */
private val CANONICAL_UUID = Regex(
    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
)

fun isCanonicalUuid(s: String): Boolean = CANONICAL_UUID.matches(s)

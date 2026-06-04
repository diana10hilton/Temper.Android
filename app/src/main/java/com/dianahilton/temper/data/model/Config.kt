@file:Suppress("PropertyName") // DB-row DTOs mirror Postgres snake_case columns 1:1.

package com.dianahilton.temper.data.model

import com.dianahilton.temper.data.util.Semver
import kotlinx.serialization.Serializable

/**
 * Remote-config, subscription, AI-identify, and profile-filter models.
 * Ported from iOS `Models.swift` / `Services.swift`.
 */

// ── Feature flags ───────────────────────────────────────────────────────────

@Serializable
data class DBFeatureFlag(
    val id: String,
    val feature: String,
    val enabled: Boolean,
    val requires_paid: Boolean = false,
    val min_app_version: String? = null,
    val max_app_version: String? = null,
    val platforms: List<String> = emptyList(),
    val description: String? = null,
)

/** Feature flag resolved for the current device/user context. */
data class FeatureFlag(
    val id: String,
    val feature: String,
    val enabled: Boolean,
    val requiresPaid: Boolean,
    val minAppVersion: String? = null,
    val maxAppVersion: String? = null,
) {
    /** Available to this user given Pro status + current app version. Mirrors iOS. */
    fun isAvailable(isPro: Boolean, appVersion: String): Boolean {
        if (!enabled) return false
        minAppVersion?.let { if (Semver.isLessThan(appVersion, it)) return false }
        maxAppVersion?.let { if (Semver.isLessThan(it, appVersion)) return false }
        if (requiresPaid && !isPro) return false
        return true
    }
}

fun DBFeatureFlag.toResolved() = FeatureFlag(
    id = id,
    feature = feature,
    enabled = enabled,
    requiresPaid = requires_paid,
    minAppVersion = min_app_version,
    maxAppVersion = max_app_version,
)

// ── Subscriptions (server-side purchase record; entitlement is gated there) ──

@Serializable
data class DBSubscription(
    val id: String,
    val user_id: String,
    val product_id: String,
    val status: String,        // active | expired | cancelled | grace_period
    val platform: String,
    val purchased_at: String,
    val expires_at: String? = null,
    val created_at: String? = null,
    val updated_at: String? = null,
)

// ── AI bar identification (edge-function output; camelCase JSON keys) ────────

@Serializable
data class BarIdentification(
    val brand: String,
    val name: String,
    val origin: String,
    val cacaoPercentage: Int? = null,
    val chocolateType: String? = null, // "dark" | "milk" | "white" | null
    val tastingNotes: List<String> = emptyList(),
    val inclusions: String = "",
    val makerOrigin: String = "",
)

/**
 * One bar identified in a multi-photo batch (the `identify-bars-batch` edge
 * function). [index] ties the result back to its input image. Mirrors iOS
 * `BatchBarIdentification`; `tastingNotes` defaults to empty so a missing array
 * decodes cleanly.
 */
@Serializable
data class BatchBarIdentification(
    val index: Int,
    val brand: String,
    val name: String,
    val origin: String,
    val cacaoPercentage: Int? = null,
    val chocolateType: String? = null,
    val tastingNotes: List<String> = emptyList(),
    val inclusions: String? = null,
    val makerOrigin: String? = null,
)

// ── Profile filter (timeline / map / score drill-downs) ──────────────────────

enum class ProfileFilterSource { TIMELINE, MAP, SCORE }

sealed interface ProfileFilter {
    data object None : ProfileFilter
    data class Origin(val origin: String) : ProfileFilter
    data class Score(val score: Int) : ProfileFilter
    data class Year(val year: String) : ProfileFilter
    data class YearMonth(val year: String, val month: String) : ProfileFilter

    val label: String
        get() = when (this) {
            None -> ""
            is Origin -> "Showing bars from $origin"
            is Score -> "Showing bars rated $score"
            is Year -> "Showing bars from $year"
            is YearMonth -> "Showing bars from $month $year"
        }

    val source: ProfileFilterSource?
        get() = when (this) {
            None -> null
            is Origin -> ProfileFilterSource.MAP
            is Score -> ProfileFilterSource.SCORE
            is Year, is YearMonth -> ProfileFilterSource.TIMELINE
        }
}

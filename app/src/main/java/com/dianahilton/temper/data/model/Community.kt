@file:Suppress("PropertyName") // DB-row DTOs mirror Postgres snake_case columns 1:1.

package com.dianahilton.temper.data.model

import kotlinx.serialization.Serializable

/**
 * Community feed + social-interaction models. Ported from iOS `Models.swift`.
 *
 * [DBCommunityEntry] is read from the `community_feed` view (a `security_invoker`
 * view — RLS still applies). Fields that the underlying nullable `bars` columns
 * can emit as NULL are given non-null defaults; the repository's JSON decoder is
 * configured with `coerceInputValues = true` so a stray NULL coerces to the
 * default instead of crashing the whole feed decode (mirrors the iOS custom
 * decoder). `affiliate_url`/`discount_code` are joined from `bar_affiliates`.
 */
@Serializable
data class DBCommunityEntry(
    val id: String,
    val user_id: String,
    override val brand: String = "",
    override val name: String = "",
    override val origin: String = "",
    val region: String = "",
    val inclusions: String? = null,
    val maker_origin: String? = null,
    val chocolate_type: String = "",
    override val rating: Double = 0.0,
    override val cacao: Int = 0,
    val photo_url: String? = null,
    val photo_urls: List<String>? = null,
    val created_at: String? = null,
    val user_name: String? = null,
    val username: String? = null,
    val user_avatar: String? = null,
    val notes: String? = null,
    val tags: List<String>? = null,
    val date_tried: String? = null,
    val score_look: Double? = null,
    val score_aroma: Double? = null,
    val score_flavor: Double? = null,
    val score_texture: Double? = null,
    val score_finish: Double? = null,
    val affiliate_url: String? = null,
    val discount_code: String? = null,
) : BarStatsSource {
    override val statsTags: List<String> get() = tags.orEmpty()
    // created_at is full ISO 8601; date_tried is only "yyyy-MM-dd"/"yyyy-MM"
    // which parseISO can't handle — matches the iOS conformance.
    override val statsDateISO: String? get() = created_at

    /** Main photo first, then extras; empty strings filtered out (Postgres
     *  `text[]` can carry them). */
    val allPhotoURLs: List<String>
        get() = buildList {
            photo_url?.takeIf { it.isNotEmpty() }?.let { add(it) }
            photo_urls?.forEach { if (it.isNotEmpty()) add(it) }
        }
}

/**
 * Deduplicated bar identity + moderator-curated affiliate link, read from the
 * `bar_affiliates_with_stats` view (catalog row + community rating aggregates).
 * Writes are moderator-only (enforced by RLS).
 */
@Serializable
data class DBBarAffiliate(
    val id: String,
    val norm_brand: String,
    val norm_name: String,
    val cacao: Int,
    val brand: String,
    val name: String,
    val origin: String? = null,
    val region: String? = null,
    val chocolate_type: String? = null,
    val inclusions: String? = null,
    val maker_origin: String? = null,
    val affiliate_url: String,
    val discount_code: String? = null,
    val added_by: String? = null,
    val updated_by: String? = null,
    val source_bar_id: String? = null,
    val created_at: String? = null,
    val updated_at: String? = null,
    val avg_rating: Double = 0.0,
    val post_count: Int = 0,
)

@Serializable
data class DBPostLike(
    val id: String,
    val user_id: String,
    val bar_id: String,
    val created_at: String? = null,
)

@Serializable
data class DBPostComment(
    val id: String,
    val user_id: String,
    val bar_id: String,
    val content: String,
    val created_at: String? = null,
)

/** A comment enriched with its author, assembled for display. */
data class CommentWithUser(
    val id: String,
    val userId: String,
    val content: String,
    val createdAt: String,
    val displayName: String,
    val username: String? = null,
    val avatarUrl: String? = null,
)

/** A like enriched with the liker, for the "who liked" list. `id` == `userId`. */
data class LikeWithUser(
    val userId: String,
    val displayName: String,
    val username: String? = null,
    val avatarUrl: String? = null,
    val createdAt: String? = null,
) {
    val id: String get() = userId
}

@Serializable
data class DBReport(
    val id: String,
    val reporter_id: String? = null,
    val bar_id: String,
    val reason: String,
    val details: String? = null,
    val status: String,
    val created_at: String? = null,
)

// ── Notifications ────────────────────────────────────────────────────────────

/**
 * One row in the activity feed (a like/comment on the user's own post, a new
 * follower, or an @mention). Assembled client-side by [NotificationsRepository];
 * not a DB row. Ported from iOS `NotificationItem`.
 */
data class NotificationItem(
    val id: String,
    val kind: NotificationKind,
    /** null for [NotificationKind.Follow] (a follow isn't tied to a bar). */
    val barId: String?,
    val barName: String,
    val actorUserId: String,
    val actorName: String,
    val actorAvatar: String? = null,
    val actorUsername: String? = null,
    val createdAt: String,
)

/** What an actor did. [Comment]/[Mention] carry the comment body for the preview. */
sealed interface NotificationKind {
    data object Like : NotificationKind
    data class Comment(val content: String) : NotificationKind
    data object Follow : NotificationKind
    data class Mention(val content: String) : NotificationKind
}

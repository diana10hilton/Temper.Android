@file:Suppress("PropertyName") // DB-row DTOs mirror Postgres snake_case columns 1:1.

package com.dianahilton.temper.data.repo

import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.data.model.DBPostComment
import com.dianahilton.temper.data.model.DBPostLike
import com.dianahilton.temper.data.model.NotificationItem
import com.dianahilton.temper.data.model.NotificationKind
import com.dianahilton.temper.data.util.isCanonicalUuid
import com.dianahilton.temper.data.util.parseISO
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * The activity feed: likes & comments on the user's own posts, new followers, and
 * @mentions of the user in any comment. Aggregated entirely client-side from four
 * tables, exactly like iOS `fetchNotifications` in `TemperDB.swift`.
 *
 * All keys are compared lowercase to match Postgres' case-insensitive `uuid`
 * equality (the raw JSON strings are already lowercase, but we normalise defensively).
 */
object NotificationsRepository {
    private val client get() = SupabaseModule.client

    /**
     * Build the notification list for [userId], newest first. [username] (the
     * caller's own handle) is needed to find @mentions; pass null to skip them.
     */
    suspend fun fetchNotifications(userId: String, username: String? = null): List<NotificationItem> {
        // 1. The user's own community posts (a post's id IS its bar id downstream).
        val myPosts = client.postgrest.from("community_feed")
            .select { filter { eq("user_id", userId) } }
            .decodeList<DBCommunityEntry>()
        val myBarIds = myPosts.map { it.id.lowercase() }
        val barNameMap = myPosts.associate { it.id.lowercase() to "${it.brand} ${it.name}" }

        // 2 & 3. Recent likes + comments on those posts (excluding the user's own),
        // only worth querying if the user has any posts.
        var likes: List<DBPostLike> = emptyList()
        var comments: List<DBPostComment> = emptyList()
        if (myPosts.isNotEmpty()) {
            likes = client.postgrest.from("post_likes")
                .select {
                    filter {
                        isIn("bar_id", myBarIds)
                        neq("user_id", userId)
                    }
                    order("created_at", Order.DESCENDING)
                    limit(50)
                }
                .decodeList()

            comments = client.postgrest.from("post_comments")
                .select {
                    filter {
                        isIn("bar_id", myBarIds)
                        neq("user_id", userId)
                    }
                    order("created_at", Order.DESCENDING)
                    limit(50)
                }
                .decodeList()
        }

        // 4. Recent followers — always fetched (not gated on having posts).
        val followers = client.postgrest.from("following")
            .select(Columns.list("id", "follower_id", "created_at")) {
                filter { eq("following_id", userId) }
                order("created_at", Order.DESCENDING)
                limit(50)
            }
            .decodeList<FollowNotificationRow>()

        // 5. Comments that @mention the caller (on ANY post). Two-stage match: an
        // `ilike` prefilter so the DB does the heavy lifting, then a client-side
        // word-boundary regex so `@alex` doesn't match `@alexandra`.
        var mentionComments: List<DBPostComment> = emptyList()
        var mentionBarNameMap: Map<String, String> = emptyMap()
        val sanitized = (username ?: "").take(50).filter { it.isLetterOrDigit() || it == '_' }
        if (sanitized.isNotEmpty()) {
            mentionComments = client.postgrest.from("post_comments")
                .select {
                    filter {
                        ilike("content", "%@$sanitized%")
                        neq("user_id", userId)
                    }
                    order("created_at", Order.DESCENDING)
                    limit(50)
                }
                .decodeList()

            // `\b` treats [A-Za-z0-9_] as word chars — exactly the set the username
            // sanitiser keeps, so this is symmetric with the `@`-prefix we matched.
            val regex = Regex("@" + Regex.escape(sanitized) + "\\b", RegexOption.IGNORE_CASE)
            mentionComments = mentionComments.filter { regex.containsMatchIn(it.content) }

            // Drop mentions already surfaced as "comment on my post".
            val ownPostCommentIds = comments.map { it.id }.toSet()
            mentionComments = mentionComments.filter { it.id !in ownPostCommentIds }

            // Resolve bar names for the mentioned posts from the base `bars` table.
            val mentionBarIds = mentionComments.map { it.bar_id.lowercase() }.toSet().toList()
            if (mentionBarIds.isNotEmpty()) {
                mentionBarNameMap = client.postgrest.from("bars")
                    .select(Columns.list("id", "brand", "name")) { filter { isIn("id", mentionBarIds) } }
                    .decodeList<BarInfoRow>()
                    .associate { it.id.lowercase() to "${it.brand} ${it.name}" }
            }
        }

        // 6. Resolve actor profiles for every distinct actor across all categories.
        val allActorIds = (
            likes.map { it.user_id.lowercase() } +
                comments.map { it.user_id.lowercase() } +
                followers.map { it.follower_id.lowercase() } +
                mentionComments.map { it.user_id.lowercase() }
            ).toSet().toList()
        val profileMap: Map<String, ActorProfileRow> =
            if (allActorIds.isEmpty()) emptyMap()
            else client.postgrest.from("profiles")
                .select(Columns.list("id", "display_name", "avatar_url", "username")) {
                    filter { isIn("id", allActorIds) }
                }
                .decodeList<ActorProfileRow>()
                .associateBy { it.id.lowercase() }

        // Assemble. Missing actor → "Someone"; missing bar name → "a bar".
        val items = buildList {
            for (like in likes) {
                val p = profileMap[like.user_id.lowercase()]
                add(
                    NotificationItem(
                        id = like.id, kind = NotificationKind.Like,
                        barId = like.bar_id,
                        barName = barNameMap[like.bar_id.lowercase()] ?: "a bar",
                        actorUserId = like.user_id,
                        actorName = p?.display_name ?: "Someone",
                        actorAvatar = p?.avatar_url, actorUsername = p?.username,
                        createdAt = like.created_at ?: "",
                    )
                )
            }
            for (comment in comments) {
                val p = profileMap[comment.user_id.lowercase()]
                add(
                    NotificationItem(
                        id = comment.id, kind = NotificationKind.Comment(comment.content),
                        barId = comment.bar_id,
                        barName = barNameMap[comment.bar_id.lowercase()] ?: "a bar",
                        actorUserId = comment.user_id,
                        actorName = p?.display_name ?: "Someone",
                        actorAvatar = p?.avatar_url, actorUsername = p?.username,
                        createdAt = comment.created_at ?: "",
                    )
                )
            }
            for (follow in followers) {
                // Matches the iOS `UUID(uuidString:)` guards: skip rows whose ids
                // aren't canonical UUIDs (Java's parser is laxer, so check explicitly).
                if (!isCanonicalUuid(follow.follower_id) || !isCanonicalUuid(follow.id)) continue
                val p = profileMap[follow.follower_id.lowercase()]
                add(
                    NotificationItem(
                        id = follow.id, kind = NotificationKind.Follow,
                        barId = null, barName = "",
                        actorUserId = follow.follower_id,
                        actorName = p?.display_name ?: "Someone",
                        actorAvatar = p?.avatar_url, actorUsername = p?.username,
                        createdAt = follow.created_at ?: "",
                    )
                )
            }
            for (mc in mentionComments) {
                val p = profileMap[mc.user_id.lowercase()]
                add(
                    NotificationItem(
                        id = mc.id, kind = NotificationKind.Mention(mc.content),
                        barId = mc.bar_id,
                        barName = mentionBarNameMap[mc.bar_id.lowercase()]
                            ?: barNameMap[mc.bar_id.lowercase()] ?: "a bar",
                        actorUserId = mc.user_id,
                        actorName = p?.display_name ?: "Someone",
                        actorAvatar = p?.avatar_url, actorUsername = p?.username,
                        createdAt = mc.created_at ?: "",
                    )
                )
            }
        }

        // Newest first; unparseable dates sort to the bottom (== iOS distantPast).
        return items.sortedByDescending { parseISO(it.createdAt) ?: Instant.MIN }
    }
}

// ── Wire DTOs (snake_case = Postgres columns) ────────────────────────────────

@Serializable
private data class FollowNotificationRow(
    val id: String,
    val follower_id: String,
    val created_at: String? = null,
)

@Serializable
private data class BarInfoRow(val id: String, val brand: String, val name: String)

@Serializable
private data class ActorProfileRow(
    val id: String,
    val display_name: String? = null,
    val avatar_url: String? = null,
    val username: String? = null,
)

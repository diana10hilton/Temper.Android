@file:Suppress("PropertyName") // DB-row DTOs + payloads mirror Postgres snake_case 1:1.

package com.dianahilton.temper.data.repo

import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.CommentWithUser
import com.dianahilton.temper.data.model.DBPostComment
import com.dianahilton.temper.data.model.DBPostLike
import com.dianahilton.temper.data.model.LikeWithUser
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.Serializable

/**
 * Likes + comments on community posts (`post_likes` / `post_comments`). Ported
 * from the likes/comments sections of iOS `TemperDB.swift`. The count helpers
 * select only id/bar_id and tally client-side to minimise transfer, exactly like
 * iOS; the per-bar maps are keyed by the (lowercase) bar id.
 */
object InteractionsRepository {
    private val client get() = SupabaseModule.client

    // ── Likes ────────────────────────────────────────────────────────────────

    suspend fun likePost(userId: String, barId: String) {
        client.postgrest.from("post_likes")
            .insert(LikePayload(user_id = userId, bar_id = barId))
    }

    suspend fun unlikePost(userId: String, barId: String) {
        client.postgrest.from("post_likes").delete {
            filter {
                eq("user_id", userId)
                eq("bar_id", barId)
            }
        }
    }

    suspend fun fetchLikes(barId: String): List<DBPostLike> =
        client.postgrest.from("post_likes")
            .select { filter { eq("bar_id", barId) } }
            .decodeList()

    /** The set of bar ids the user has liked (drives the filled-heart state). */
    suspend fun fetchLikedBarIds(userId: String): Set<String> =
        client.postgrest.from("post_likes")
            .select(Columns.list("bar_id")) { filter { eq("user_id", userId) } }
            .decodeList<BarIdRow>()
            .map { it.bar_id }
            .toSet()

    /** Like counts per bar, tallied client-side. Empty input → empty map. */
    suspend fun fetchLikeCounts(barIds: List<String>): Map<String, Int> {
        if (barIds.isEmpty()) return emptyMap()
        return client.postgrest.from("post_likes")
            .select { filter { isIn("bar_id", barIds.map { it.lowercase() }) } }
            .decodeList<DBPostLike>()
            .groupingBy { it.bar_id }
            .eachCount()
    }

    /** Likes for a bar joined to the liker's profile, newest first ("who liked"). */
    suspend fun fetchLikesWithUsers(barId: String): List<LikeWithUser> =
        client.postgrest.from("post_likes")
            .select(
                Columns.raw(
                    "user_id, created_at, profiles!post_likes_user_id_profiles_fkey(display_name, username, avatar_url)"
                )
            ) {
                filter { eq("bar_id", barId) }
                order("created_at", Order.DESCENDING)
            }
            .decodeList<LikeWithUserRow>()
            .map {
                LikeWithUser(
                    userId = it.user_id,
                    displayName = it.profiles.display_name,
                    username = it.profiles.username,
                    avatarUrl = it.profiles.avatar_url,
                    createdAt = it.created_at,
                )
            }

    // ── Comments ─────────────────────────────────────────────────────────────

    /** Comments for a bar, oldest first, capped at [limit] (default 100). */
    suspend fun fetchComments(barId: String, limit: Int = 100): List<DBPostComment> =
        client.postgrest.from("post_comments")
            .select {
                filter { eq("bar_id", barId) }
                order("created_at", Order.ASCENDING)
                limit(limit.toLong())
            }
            .decodeList()

    /** Add a comment and return the inserted row. */
    suspend fun addComment(userId: String, barId: String, content: String): DBPostComment =
        client.postgrest.from("post_comments")
            .insert(CommentPayload(user_id = userId, bar_id = barId, content = content)) { select() }
            .decodeSingle()

    suspend fun deleteComment(id: String) {
        client.postgrest.from("post_comments").delete { filter { eq("id", id) } }
    }

    /** Comment count for one bar (selects ids only, counts client-side). */
    suspend fun fetchCommentCount(barId: String): Int =
        client.postgrest.from("post_comments")
            .select(Columns.list("id")) { filter { eq("bar_id", barId) } }
            .decodeList<IdRow>()
            .size

    /** Comment counts per bar, tallied client-side. Empty input → empty map. */
    suspend fun fetchCommentCounts(barIds: List<String>): Map<String, Int> {
        if (barIds.isEmpty()) return emptyMap()
        return client.postgrest.from("post_comments")
            .select(Columns.list("bar_id")) { filter { isIn("bar_id", barIds.map { it.lowercase() }) } }
            .decodeList<BarIdRow>()
            .groupingBy { it.bar_id }
            .eachCount()
    }

    /** Comments for a bar enriched with author profiles. Missing author → "Taster". */
    suspend fun fetchCommentsWithUsers(barId: String): List<CommentWithUser> {
        val comments = fetchComments(barId)
        if (comments.isEmpty()) return emptyList()

        val userIds = comments.map { it.user_id.lowercase() }.toSet().toList()
        val map = client.postgrest.from("profiles")
            .select { filter { isIn("id", userIds) } }
            .decodeList<CommentProfileRow>()
            .associateBy { it.id.lowercase() }

        return comments.map { c ->
            val p = map[c.user_id.lowercase()]
            CommentWithUser(
                id = c.id, userId = c.user_id, content = c.content,
                createdAt = c.created_at ?: "",
                displayName = p?.display_name ?: "Taster",
                username = p?.username, avatarUrl = p?.avatar_url,
            )
        }
    }
}

// ── Wire DTOs (snake_case = Postgres columns) ────────────────────────────────

@Serializable
private data class LikePayload(val user_id: String, val bar_id: String)

@Serializable
private data class CommentPayload(val user_id: String, val bar_id: String, val content: String)

@Serializable
private data class BarIdRow(val bar_id: String)

@Serializable
private data class IdRow(val id: String)

@Serializable
private data class LikeWithUserRow(
    val user_id: String,
    val created_at: String? = null,
    val profiles: LikeProfileRow,
)

@Serializable
private data class LikeProfileRow(
    val display_name: String,
    val username: String? = null,
    val avatar_url: String? = null,
)

@Serializable
private data class CommentProfileRow(
    val id: String,
    val display_name: String,
    val username: String? = null,
    val avatar_url: String? = null,
)

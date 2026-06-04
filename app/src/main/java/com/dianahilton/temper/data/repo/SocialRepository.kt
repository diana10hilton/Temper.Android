@file:Suppress("PropertyName") // DB-row DTOs + follow payload mirror Postgres snake_case 1:1.

package com.dianahilton.temper.data.repo

import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.Follower
import com.dianahilton.temper.data.model.Following
import com.dianahilton.temper.data.model.UserSearchResult
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.serialization.Serializable

/**
 * Social graph: user search, follow/unfollow, and follower/following lists.
 * Ported from the following/followers section of iOS `TemperDB.swift`.
 *
 * NOTE: `isUsernameAvailable` lives in `AuthRepository` (the sign-up flow) and
 * `fetchCommunityEntry` lives in `FeedRepository`, so neither is duplicated here.
 */
object SocialRepository {
    private val client get() = SupabaseModule.client

    /**
     * Display name + username for one profile, or null if absent. The returned
     * [ProfileDisplay.displayName] is never blank — it falls back to the username
     * and then to "a moderator" (used by the "replacing existing link" banner).
     */
    suspend fun fetchProfileDisplay(id: String): ProfileDisplay? {
        val row = client.postgrest.from("profiles")
            .select(Columns.list("display_name", "username")) {
                filter { eq("id", id) }
                limit(1)
            }
            .decodeList<ProfileDisplayRow>()
            .firstOrNull() ?: return null
        val display = row.display_name.orEmpty().trim()
        val name = display.ifEmpty { row.username ?: "a moderator" }
        return ProfileDisplay(displayName = name, username = row.username)
    }

    /**
     * Search profiles by username or display name (max 20 results). The query is
     * whitelisted to letters/digits/space/`_`/`-` (hyphen kept so "Jane-Doe" stays
     * searchable by name) and capped at 100 chars to prevent PostgREST filter
     * injection. An empty post-sanitize query returns nothing. [excludingUserId]
     * drops the caller from their own results (case-insensitive, like UUID eq).
     */
    suspend fun searchUsers(query: String, excludingUserId: String? = null): List<UserSearchResult> {
        val q = query.take(100)
            .filter { it.isLetterOrDigit() || it == ' ' || it == '_' || it == '-' }
            .trim()
        if (q.isEmpty()) return emptyList()
        return client.postgrest.from("profiles")
            .select {
                filter {
                    or {
                        ilike("username", "%$q%")
                        ilike("display_name", "%$q%")
                    }
                }
                limit(20)
            }
            .decodeList<SearchUserRow>()
            .filter { excludingUserId == null || !it.id.equals(excludingUserId, ignoreCase = true) }
            .map { UserSearchResult(id = it.id, displayName = it.display_name, username = it.username, avatarUrl = it.avatar_url) }
    }

    /** Profiles the user follows ("I follow them"), each joined to its profile. */
    suspend fun fetchFollowing(userId: String): List<Following> {
        val rels = client.postgrest.from("following")
            .select { filter { eq("follower_id", userId) } }
            .decodeList<FollowEdgeRow>()
        if (rels.isEmpty()) return emptyList()

        val map = client.postgrest.from("profiles")
            .select { filter { isIn("id", rels.map { it.following_id }) } }
            .decodeList<FollowProfileRow>()
            .associateBy { it.id }

        return rels.mapNotNull { rel ->
            val p = map[rel.following_id] ?: return@mapNotNull null
            Following(
                id = rel.id, followerId = rel.follower_id, followingId = rel.following_id,
                followingName = p.display_name, followingUsername = p.username, followingAvatar = p.avatar_url,
            )
        }
    }

    /** Profiles that follow the user ("they follow me"), each joined to its profile. */
    suspend fun fetchFollowers(userId: String): List<Follower> {
        val rels = client.postgrest.from("following")
            .select { filter { eq("following_id", userId) } }
            .decodeList<FollowEdgeRow>()
        if (rels.isEmpty()) return emptyList()

        val map = client.postgrest.from("profiles")
            .select { filter { isIn("id", rels.map { it.follower_id }) } }
            .decodeList<FollowProfileRow>()
            .associateBy { it.id }

        return rels.mapNotNull { rel ->
            val p = map[rel.follower_id] ?: return@mapNotNull null
            Follower(
                id = rel.id, followerId = rel.follower_id,
                followerName = p.display_name, followerUsername = p.username, followerAvatar = p.avatar_url,
            )
        }
    }

    /** Follow [followingId]. [followerId] must be the caller (RLS `auth.uid()`). */
    suspend fun followUser(followerId: String, followingId: String) {
        client.postgrest.from("following")
            .insert(FollowPayload(follower_id = followerId, following_id = followingId))
    }

    suspend fun unfollowUser(followerId: String, followingId: String) {
        client.postgrest.from("following").delete {
            filter {
                eq("follower_id", followerId)
                eq("following_id", followingId)
            }
        }
    }
}

/** Display tuple returned by [SocialRepository.fetchProfileDisplay]. */
data class ProfileDisplay(val displayName: String, val username: String?)

// ── Wire DTOs (snake_case = Postgres columns) ────────────────────────────────

@Serializable
private data class ProfileDisplayRow(val display_name: String? = null, val username: String? = null)

@Serializable
private data class SearchUserRow(
    val id: String,
    val display_name: String,
    val username: String? = null,
    val avatar_url: String? = null,
)

@Serializable
private data class FollowEdgeRow(val id: String, val follower_id: String, val following_id: String)

@Serializable
private data class FollowProfileRow(
    val id: String,
    val display_name: String,
    val username: String? = null,
    val avatar_url: String? = null,
)

@Serializable
private data class FollowPayload(val follower_id: String, val following_id: String)

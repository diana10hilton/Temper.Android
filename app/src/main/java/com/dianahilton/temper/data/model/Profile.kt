@file:Suppress("PropertyName") // DB-row DTOs mirror Postgres snake_case columns 1:1.

package com.dianahilton.temper.data.model

import kotlinx.serialization.Serializable

/**
 * User profile + social-graph models. Ported from iOS `Models.swift`.
 * The domain [UserProfile] is assembled in the repository from a [DBProfile]
 * row plus the auth user's email; the social rows ([Following]/[Follower]/
 * [UserSearchResult]) are built from joined profile lookups.
 */

data class UserProfile(
    val displayName: String,
    val bio: String,
    val email: String,
    val initials: String,
    val avatarURL: String? = null,
    val photoFileName: String? = null, // local cached avatar, like bars
    val username: String? = null,
    val role: String = "user",         // "user" | "moderator" | "admin"
    val hasPassword: Boolean = true,
) {
    /** Gates moderator-only surfaces (e.g. affiliate-URL editing). Mirrors iOS. */
    val isModerator: Boolean get() = role == "moderator" || role == "admin"

    companion object {
        val EMPTY = UserProfile(displayName = "", bio = "", email = "", initials = "")
    }
}

@Serializable
data class DBProfile(
    val id: String,
    val display_name: String,
    val bio: String,
    val avatar_url: String? = null,
    val username: String? = null,
    val role: String? = null,
    val has_ai_access: Boolean? = null, // per-user AI override (DB default true)
    val has_password: Boolean? = null,  // false for legacy Apple-only accounts
)

/** One-way "I follow them" edge (assembled with the followee's profile). */
data class Following(
    val id: String,
    val followerId: String,
    val followingId: String,
    val followingName: String,
    val followingUsername: String? = null,
    val followingAvatar: String? = null,
)

/** Reverse edge: "they follow me". */
data class Follower(
    val id: String,
    val followerId: String,
    val followerName: String,
    val followerUsername: String? = null,
    val followerAvatar: String? = null,
)

/** Result row for the user-search sheet. */
data class UserSearchResult(
    val id: String,
    val displayName: String,
    val username: String? = null,
    val avatarUrl: String? = null,
)

/**
 * Initials from a display name, falling back to the username. Ported from iOS
 * `initialsFor` (Services.swift): two words → first letter of each; otherwise
 * the first two characters. Upper-cased.
 */
fun initialsFor(displayName: String?, username: String?): String {
    val name = displayName.orEmpty().trim()
    val source = name.ifEmpty { username ?: "?" }
    val parts = source.split(" ").filter { it.isNotEmpty() }
    return if (parts.size >= 2) {
        "${parts[0].take(1)}${parts[1].take(1)}".uppercase()
    } else {
        source.take(2).uppercase()
    }
}

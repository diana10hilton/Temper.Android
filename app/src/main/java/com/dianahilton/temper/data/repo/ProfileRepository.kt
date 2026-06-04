@file:Suppress("PropertyName") // Update/upsert payloads mirror Postgres snake_case columns 1:1.

package com.dianahilton.temper.data.repo

import android.graphics.Bitmap
import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.DBProfile
import com.dianahilton.temper.data.model.UserProfile
import com.dianahilton.temper.data.util.isCanonicalUuid
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.Serializable

/**
 * Profile read/write + account deletion. Ported from the profile section of iOS
 * `TemperDB.swift`.
 *
 * NOTE: username availability lives in `AuthRepository.isUsernameAvailable` (it
 * runs during the anon sign-up flow), so it is intentionally not duplicated here.
 *
 * When [upsertProfile] is given an [Bitmap], the avatar is uploaded via
 * [PhotoRepository.uploadAvatar] first and the resulting URL stored; otherwise the
 * passed [existingAvatarURL] is preserved.
 */
object ProfileRepository {
    private val client get() = SupabaseModule.client

    /**
     * Fetch and sanitize the signed-in user's profile.
     *
     * The returned [UserProfile.email] is left blank: iOS `fetchProfile` returns it
     * empty and the DataManager merges the auth email back in afterwards — we keep
     * that split so the repository stays a pure DB read.
     */
    suspend fun fetchProfile(userId: String): UserProfile {
        val row = client.postgrest.from("profiles")
            .select { filter { eq("id", userId) } }
            .decodeSingle<DBProfile>()

        // Treat garbage display names — a bare UUID, or a long space-free random
        // string — as empty, exactly like iOS `fetchProfile`.
        val rawName = row.display_name.trim()
        val looksLikeUUID = isCanonicalUuid(rawName)
        val cleanName =
            if (looksLikeUUID || (rawName.length > 20 && !rawName.contains(" "))) "" else rawName

        // Initials use the display name, falling back to the username. This mirrors
        // the inline computation in iOS `fetchProfile` (which differs slightly from
        // the shared `initialsFor`: an all-empty source yields "" here, not "?").
        val nameForInitials = cleanName.ifEmpty { row.username.orEmpty() }
        val parts = nameForInitials.split(" ").filter { it.isNotEmpty() }
        val initials = if (parts.size >= 2)
            "${parts[0].take(1)}${parts[1].take(1)}".uppercase()
        else nameForInitials.take(2).uppercase()

        return UserProfile(
            displayName = cleanName,
            bio = row.bio,
            email = "", // merged in by the caller from the auth session, like iOS
            initials = initials,
            avatarURL = row.avatar_url,
            photoFileName = null,
            username = row.username,
            role = row.role ?: "user",
            hasPassword = row.has_password ?: true,
        )
    }

    /** Mark a legacy (Apple-only) account as having a password, after setup. */
    suspend fun markPasswordSet(userId: String) {
        client.postgrest.from("profiles")
            .update(MarkPasswordPayload(has_password = true)) { filter { eq("id", userId) } }
    }

    /**
     * Create or update the profile row. When [image] is non-null it's uploaded as
     * the new avatar (≤400px JPEG) and its URL stored; otherwise [existingAvatarURL]
     * is kept. [username]/[avatar_url] are omitted from the write when null so they
     * keep their stored values — mirrors Swift's `encodeIfPresent` for nil optionals.
     * Conflict resolves on the `id` primary key, same as the iOS upsert.
     */
    suspend fun upsertProfile(
        userId: String,
        name: String,
        bio: String,
        username: String? = null,
        image: Bitmap? = null,
        existingAvatarURL: String? = null,
    ) {
        val photoURL = if (image != null) PhotoRepository.uploadAvatar(image, userId) else existingAvatarURL
        val payload = UpsertProfilePayload(
            id = userId,
            display_name = name,
            bio = bio,
            avatar_url = photoURL,
            username = username,
        )
        client.postgrest.from("profiles").upsert(payload)
    }

    /**
     * Permanently delete the user's account. Photos are cleaned up first (best
     * effort — Storage isn't transactional, so failures here are swallowed), then a
     * single `delete_user` RPC atomically removes bars/wishlist/follows/profile and
     * the auth user inside one Postgres transaction. Ported from iOS `deleteAccount`.
     */
    suspend fun deleteAccount(userId: String) {
        val userDir = userId.lowercase()
        runCatching {
            val bucket = client.storage.from("bar-photos")
            val files = bucket.list(userDir)
            if (files.isNotEmpty()) {
                bucket.delete(files.map { "$userDir/${it.name}" })
            }
        }
        client.postgrest.rpc("delete_user")
    }
}

// ── Wire payloads (snake_case = Postgres columns) ────────────────────────────

@Serializable
private data class MarkPasswordPayload(val has_password: Boolean)

@Serializable
private data class UpsertProfilePayload(
    val id: String,
    val display_name: String,
    val bio: String,
    val avatar_url: String? = null,
    val username: String? = null,
)

package com.dianahilton.temper.data.auth

import com.dianahilton.temper.data.SupabaseModule
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Thin wrapper over Supabase Auth + Postgrest, mirroring the iOS `AuthManager`
 * surface. Methods throw on failure; mapping to user-facing copy happens in the
 * view model, exactly like iOS funnels everything through `friendlyAuthError`.
 */
object AuthRepository {
    private val client get() = SupabaseModule.client

    /** Drives the auth gate. Starts at [SessionStatus.Initializing], then flips
     *  to Authenticated/NotAuthenticated once the persisted session is loaded. */
    val sessionStatus: StateFlow<SessionStatus> get() = client.auth.sessionStatus

    fun currentUserEmail(): String = client.auth.currentUserOrNull()?.email.orEmpty()

    /** The signed-in user's id (a Postgres `uuid` as a string), or null when no
     *  session is loaded. Mirrors iOS `AuthManager.userId`; repositories need it to
     *  satisfy the `auth.uid() = user_id` RLS policies. */
    fun currentUserId(): String? = client.auth.currentUserOrNull()?.id

    /**
     * Username is sent as metadata so the `handle_new_user()` trigger can set it
     * before RLS applies (the trigger runs SECURITY DEFINER). `display_name` is
     * intentionally omitted so the trigger's COALESCE falls back to the email
     * prefix instead of an empty string — same reasoning as iOS.
     */
    suspend fun signUp(email: String, password: String, username: String) {
        client.auth.signUpWith(Email) {
            this.email = email.trim()
            this.password = password
            data = buildJsonObject { put("username", username) }
        }
    }

    suspend fun signIn(emailOrUsername: String, password: String) {
        val resolved = resolveEmail(emailOrUsername)
        client.auth.signInWith(Email) {
            this.email = resolved
            this.password = password
        }
    }

    /** "@" present → treat as an email. Otherwise resolve the username to its
     *  email through the anon-only `get_email_for_username` RPC. */
    private suspend fun resolveEmail(emailOrUsername: String): String {
        val trimmed = emailOrUsername.trim()
        if (trimmed.contains("@")) return trimmed
        val result = client.postgrest
            .rpc("get_email_for_username", buildJsonObject { put("p_username", trimmed.lowercase()) })
            .decodeAs<EmailResult>()
        return result.email ?: throw NoSuchUsernameException()
    }

    suspend fun resetPassword(email: String) {
        client.auth.resetPasswordForEmail(email.trim())
    }

    suspend fun verifyRecoveryCode(email: String, code: String) {
        client.auth.verifyEmailOtp(
            type = OtpType.Email.RECOVERY,
            email = email.trim(),
            token = code.trim(),
        )
    }

    suspend fun updatePassword(newPassword: String) {
        client.auth.updateUser { password = newPassword }
    }

    /** Case-insensitive exact match against `profiles.username`; available when
     *  no row exists. Runs as anon during sign-up, matching iOS `TemperDB`. */
    suspend fun isUsernameAvailable(username: String): Boolean {
        val rows = client.postgrest.from("profiles")
            .select(Columns.list("username")) {
                filter { ilike("username", username) }
                limit(1)
            }
            .decodeList<JsonObject>()
        return rows.isEmpty()
    }

    suspend fun signOut() {
        client.auth.signOut()
    }
}

/** Sign-in entered a username that resolves to no account. */
class NoSuchUsernameException : Exception("No account found for that username")

@Serializable
private data class EmailResult(val email: String? = null)

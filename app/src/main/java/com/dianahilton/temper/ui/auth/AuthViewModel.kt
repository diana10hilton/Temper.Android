package com.dianahilton.temper.ui.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.auth.NoSuchUsernameException
import com.dianahilton.temper.data.offline.OfflineQueue
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Mirrors the iOS `UsernameStatus` enum used by the sign-up availability check. */
enum class UsernameStatus { IDLE, CHECKING, AVAILABLE, TAKEN, INVALID, ERROR }

/** What the root should show. Mirrors iOS `isSignedIn = session != nil && !isResettingPassword`. */
sealed interface AuthGate {
    data object Loading : AuthGate
    data object SignedOut : AuthGate
    data object SignedIn : AuthGate
}

class AuthViewModel @JvmOverloads constructor(
    private val repo: AuthRepository = AuthRepository,
) : ViewModel() {

    // Shared, cross-form UI state — the analogue of the published properties on
    // the iOS AuthManager. Field text stays local to each composable.
    var error by mutableStateOf<String?>(null)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var usernameStatus by mutableStateOf(UsernameStatus.IDLE)
        private set

    // While verifying a recovery code Supabase hands us a real session, but the
    // user still has to set a new password — keep the gate on the auth screen
    // until that finishes (iOS `isResettingPassword`).
    private val resettingPassword = MutableStateFlow(false)

    val gate: StateFlow<AuthGate> =
        combine(repo.sessionStatus, resettingPassword) { status, resetting ->
            when {
                status is SessionStatus.Initializing -> AuthGate.Loading
                status is SessionStatus.Authenticated && !resetting -> AuthGate.SignedIn
                else -> AuthGate.SignedOut
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, AuthGate.Loading)

    fun userEmail(): String = repo.currentUserEmail()

    fun clearError() { error = null }

    /** Set an inline validation message (e.g. "Passwords don't match"). */
    fun showError(message: String?) { error = message }

    fun signIn(emailOrUsername: String, password: String) {
        error = null
        isLoading = true
        viewModelScope.launch {
            try {
                repo.signIn(emailOrUsername, password)
                // Now signed in + presumably online — replay anything this user queued
                // offline in a previous session.
                OfflineQueue.retryPendingSyncIfNeeded()
            } catch (e: NoSuchUsernameException) {
                error = e.message
            } catch (e: Throwable) {
                error = friendlyAuthError(e)
            } finally {
                isLoading = false
            }
        }
    }

    fun signUp(email: String, password: String, username: String, onSuccess: () -> Unit) {
        error = null
        isLoading = true
        viewModelScope.launch {
            try {
                repo.signUp(email, password, username.lowercase())
                onSuccess()
            } catch (e: Throwable) {
                error = friendlyAuthError(e)
            } finally {
                isLoading = false
            }
        }
    }

    fun sendResetCode(email: String, onSent: () -> Unit) {
        error = null
        isLoading = true
        viewModelScope.launch {
            try {
                repo.resetPassword(email)
                onSent()
            } catch (e: Throwable) {
                error = friendlyAuthError(e)
            } finally {
                isLoading = false
            }
        }
    }

    fun verifyResetCode(email: String, code: String, onVerified: () -> Unit) {
        error = null
        isLoading = true
        resettingPassword.value = true
        viewModelScope.launch {
            try {
                repo.verifyRecoveryCode(email, code)
                onVerified()
            } catch (e: Throwable) {
                resettingPassword.value = false
                error = friendlyAuthError(e)
            } finally {
                isLoading = false
            }
        }
    }

    fun updatePassword(newPassword: String, onUpdated: () -> Unit) {
        error = null
        isLoading = true
        viewModelScope.launch {
            try {
                repo.updatePassword(newPassword)
                resettingPassword.value = false
                onUpdated()
            } catch (e: Throwable) {
                error = friendlyAuthError(e)
            } finally {
                isLoading = false
            }
        }
    }

    /** Cancel a reset that was started but not completed, so the gate is free
     *  to reflect the real session again. */
    fun cancelReset() {
        resettingPassword.value = false
        error = null
    }

    fun signOut() {
        // Stop any in-flight drain so it can't write the previous account's queued ops
        // under a new session (the drain also guards by userId; this halts it sooner).
        OfflineQueue.cancelActiveDrain()
        viewModelScope.launch { repo.signOut() }
    }

    // ── Username availability (debounced), mirroring iOS checkUsername ──────────
    private var usernameJob: Job? = null
    private val usernameRegex = Regex("^[a-z0-9_]+$")

    fun onUsernameChanged(value: String) {
        usernameJob?.cancel()
        val trimmed = value.trim().lowercase()
        when {
            trimmed.isEmpty() -> { usernameStatus = UsernameStatus.IDLE; return }
            trimmed.length < 3 || !usernameRegex.matches(trimmed) -> {
                usernameStatus = UsernameStatus.INVALID; return
            }
        }
        usernameStatus = UsernameStatus.CHECKING
        usernameJob = viewModelScope.launch {
            delay(400)
            usernameStatus = try {
                if (repo.isUsernameAvailable(trimmed)) UsernameStatus.AVAILABLE
                else UsernameStatus.TAKEN
            } catch (e: Throwable) {
                UsernameStatus.ERROR
            }
        }
    }

    /**
     * Maps Supabase/network failures to friendly copy. Ported from the string
     * fallbacks in iOS `friendlyAuthError`; the typed `AuthErrorCode` path can
     * be layered on later without changing call sites.
     */
    private fun friendlyAuthError(error: Throwable): String {
        val desc = (error.message ?: "").lowercase()
        return when {
            "invalid login" in desc || "invalid credentials" in desc ->
                "Incorrect email or password. Please try again."
            "email not confirmed" in desc ->
                "Please check your email and confirm your account first."
            "already registered" in desc || "already been registered" in desc ||
                "user already exists" in desc || "email_exists" in desc ->
                "An account with this email already exists. Try signing in instead."
            "rate limit" in desc || "too many" in desc ->
                "Please wait about a minute before requesting another email, then try again."
            "same" in desc && "password" in desc ->
                "That's already your password. Please choose a different one."
            "weak password" in desc ->
                "Please choose a stronger password (at least 8 characters)."
            "timeout" in desc || "timed out" in desc ->
                "The request timed out. Check your connection and try again."
            "network" in desc || "internet" in desc || "offline" in desc ||
                "unable to resolve host" in desc || "failed to connect" in desc ->
                "No internet connection. Please check your network and try again."
            "invalid email" in desc ->
                "Please enter a valid email address."
            "otp" in desc || "token" in desc || "expired" in desc || "code" in desc ->
                "Invalid or expired code. Please try again."
            "unique" in desc || "duplicate" in desc || "already exists" in desc ->
                "That username is already taken. Please choose another."
            else -> "Something went wrong. Please try again."
        }
    }
}

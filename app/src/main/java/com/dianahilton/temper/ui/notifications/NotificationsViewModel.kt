package com.dianahilton.temper.ui.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.model.NotificationItem
import com.dianahilton.temper.data.repo.NotificationsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class NotificationsUiState(
    val isLoading: Boolean = true,
    val items: List<NotificationItem> = emptyList(),
    val error: Boolean = false,
)

/**
 * Backs the activity feed. Assembles the user's notifications (likes, comments,
 * follows, @mentions) via [NotificationsRepository.fetchNotifications], which
 * aggregates them client-side from the interaction tables (ported in 2b-iii).
 */
class NotificationsViewModel : ViewModel() {
    private val _state = MutableStateFlow(NotificationsUiState())
    val state: StateFlow<NotificationsUiState> = _state.asStateFlow()

    fun load(username: String?) {
        val userId = AuthRepository.currentUserId() ?: run {
            _state.value = NotificationsUiState(isLoading = false)
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = false)
        viewModelScope.launch {
            runCatching { NotificationsRepository.fetchNotifications(userId, username) }
                .onSuccess { _state.value = NotificationsUiState(isLoading = false, items = it) }
                .onFailure { _state.value = NotificationsUiState(isLoading = false, error = true) }
        }
    }
}

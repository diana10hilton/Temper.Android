package com.dianahilton.temper.ui.wishlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.data.repo.BarSaveService
import com.dianahilton.temper.data.repo.WishlistRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class WishlistUiState(
    val isLoading: Boolean = true,
    val items: List<WishlistItem> = emptyList(),
)

/**
 * Backs the Want-to-Try list. Loads the user's wishlist (newest first, like iOS's
 * `recentlyAdded` default sort) and supports an optimistic delete. Edits and
 * wishlist→tried promotion go through the shared Add/Edit screen; the host reloads
 * this VM after such a save.
 */
class WishlistViewModel : ViewModel() {
    private val _state = MutableStateFlow(WishlistUiState())
    val state: StateFlow<WishlistUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        val userId = AuthRepository.currentUserId() ?: run {
            _state.value = WishlistUiState(isLoading = false)
            return
        }
        _state.value = _state.value.copy(isLoading = true)
        viewModelScope.launch {
            runCatching { WishlistRepository.fetchWishlist(userId) }
                .onSuccess { items ->
                    _state.value = WishlistUiState(
                        isLoading = false,
                        items = items.sortedByDescending { it.createdAt ?: "" },
                    )
                }
                .onFailure { _state.value = _state.value.copy(isLoading = false) }
        }
    }

    /** Remove a wishlist item optimistically, reloading from the server on failure. */
    fun delete(item: WishlistItem) {
        val userId = AuthRepository.currentUserId() ?: return
        _state.value = _state.value.copy(items = _state.value.items.filterNot { it.id == item.id })
        viewModelScope.launch {
            runCatching { BarSaveService.removeWishlist(item, userId) }.onFailure { load() }
        }
    }
}

package com.dianahilton.temper.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.model.LikeWithUser
import com.dianahilton.temper.data.repo.InteractionsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LikesUiState(
    val isLoading: Boolean = true,
    val likes: List<LikeWithUser> = emptyList(),
    val loadError: Boolean = false,
)

/** Backs [LikesListScreen]: loads the "who liked this bar" list (newest first), ported
 *  from iOS `LikesListView.loadLikes`. */
class LikesViewModel : ViewModel() {
    private val _state = MutableStateFlow(LikesUiState())
    val state: StateFlow<LikesUiState> = _state.asStateFlow()

    private var barId: String? = null

    /** Bind to a bar and (re)load its likers. Called once per sheet open via a
     *  `LaunchedEffect(barId)`, refetching each appearance like iOS `LikesListView.task`. */
    fun start(barId: String) {
        this.barId = barId
        load()
    }

    fun load() {
        val id = barId ?: return
        _state.value = _state.value.copy(isLoading = true, loadError = false)
        viewModelScope.launch {
            runCatching { InteractionsRepository.fetchLikesWithUsers(id) }
                .onSuccess { _state.value = LikesUiState(isLoading = false, likes = it, loadError = false) }
                .onFailure { _state.value = _state.value.copy(isLoading = false, loadError = true) }
        }
    }
}

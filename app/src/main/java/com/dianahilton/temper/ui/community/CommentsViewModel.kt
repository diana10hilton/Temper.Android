package com.dianahilton.temper.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.model.CommentWithUser
import com.dianahilton.temper.data.model.UserSearchResult
import com.dianahilton.temper.data.repo.InteractionsRepository
import com.dianahilton.temper.data.repo.SocialRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CommentsUiState(
    val isLoading: Boolean = true,
    val loaded: Boolean = false,
    val comments: List<CommentWithUser> = emptyList(),
    val loadError: Boolean = false,
    val draft: String = "",
    val isSending: Boolean = false,
    val actionError: String? = null,
    val mentionResults: List<UserSearchResult> = emptyList(),
)

/**
 * Backs [CommentsScreen], ported from iOS `CommentsView`: load the thread, post a
 * comment (capped at 1000 chars), delete one's own, and surface @mention suggestions
 * as the user types. The bar id is supplied once via [start]; the comment count is
 * exposed through state so the host can keep [CommunityViewModel.setCommentCount] in
 * sync (iOS writes the count straight into `DataManager.commentCounts`).
 */
class CommentsViewModel : ViewModel() {
    private val _state = MutableStateFlow(CommentsUiState())
    val state: StateFlow<CommentsUiState> = _state.asStateFlow()

    private var barId: String? = null
    private var mentionJob: Job? = null

    /** Bind to a bar and (re)load its comments. Called once per sheet open via a
     *  `LaunchedEffect(barId)`, so it refetches each time the sheet appears — matching
     *  iOS `CommentsView.task` — and also when switching to a different bar. */
    fun start(barId: String) {
        this.barId = barId
        load()
    }

    fun load() {
        val id = barId ?: return
        _state.value = _state.value.copy(isLoading = true, loadError = false)
        viewModelScope.launch {
            runCatching { InteractionsRepository.fetchCommentsWithUsers(id) }
                .onSuccess { _state.value = _state.value.copy(isLoading = false, loaded = true, comments = it, loadError = false) }
                .onFailure { _state.value = _state.value.copy(isLoading = false, loadError = true) }
        }
    }

    /** Update the draft (enforcing the 1000-char cap) and refresh mention suggestions. */
    fun onDraftChange(text: String) {
        val capped = if (text.length > 1000) text.take(1000) else text
        _state.value = _state.value.copy(draft = capped)
        handleMentionDetection(capped)
    }

    fun send() {
        val id = barId ?: return
        val userId = AuthRepository.currentUserId() ?: return
        val text = _state.value.draft.trim()
        if (text.isEmpty() || _state.value.isSending) return
        _state.value = _state.value.copy(isSending = true)
        viewModelScope.launch {
            runCatching { InteractionsRepository.addComment(userId, id, text) }
                .onSuccess {
                    _state.value = _state.value.copy(draft = "", mentionResults = emptyList())
                    load() // reload so the new comment (with its author) appears
                }
                .onFailure { _state.value = _state.value.copy(actionError = "Couldn't post comment. Please try again.") }
            _state.value = _state.value.copy(isSending = false)
        }
    }

    fun delete(comment: CommentWithUser) {
        viewModelScope.launch {
            runCatching { InteractionsRepository.deleteComment(comment.id) }
                .onSuccess {
                    _state.value = _state.value.copy(comments = _state.value.comments.filterNot { it.id == comment.id })
                }
                .onFailure { _state.value = _state.value.copy(actionError = "Couldn't delete comment. Please try again.") }
        }
    }

    fun dismissActionError() {
        _state.value = _state.value.copy(actionError = null)
    }

    fun insertMention(user: UserSearchResult) {
        val username = user.username ?: return
        val text = _state.value.draft
        val at = text.lastIndexOf('@')
        if (at < 0) return
        _state.value = _state.value.copy(draft = text.substring(0, at) + "@$username ", mentionResults = emptyList())
    }

    /** The active "@…" query at the end of the draft, or null if not mentioning —
     *  ported verbatim from iOS `activeMentionQuery` (must sit at a word boundary,
     *  and the run after the "@" can't contain a space or newline). */
    private fun activeMentionQuery(text: String): String? {
        if (text.isEmpty()) return null
        val at = text.lastIndexOf('@')
        if (at < 0) return null
        val afterAt = text.substring(at + 1)
        if (afterAt.contains(' ') || afterAt.contains('\n')) return null
        if (at != 0) {
            val before = text[at - 1]
            if (before != ' ' && before != '\n') return null
        }
        return afterAt
    }

    private fun handleMentionDetection(text: String) {
        val query = activeMentionQuery(text)
        mentionJob?.cancel()
        if (query == null) {
            _state.value = _state.value.copy(mentionResults = emptyList())
            return
        }
        mentionJob = viewModelScope.launch {
            delay(200) // debounce, matching iOS
            val results = runCatching {
                SocialRepository.searchUsers(query, excludingUserId = AuthRepository.currentUserId())
            }.getOrDefault(emptyList())
            _state.value = _state.value.copy(mentionResults = results.take(5))
        }
    }
}

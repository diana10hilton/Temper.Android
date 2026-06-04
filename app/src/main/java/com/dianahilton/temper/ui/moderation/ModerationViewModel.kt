package com.dianahilton.temper.ui.moderation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.model.DBReport
import com.dianahilton.temper.data.repo.DiscoverRepository
import com.dianahilton.temper.data.repo.ModerationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ModerationUiState(
    val isLoading: Boolean = true,
    val reports: List<DBReport> = emptyList(),
    val isStandardizing: Boolean = false,
    val statusMessage: String? = null,
)

/**
 * Backs the moderator dashboard, ported from the data side of iOS `ModerationView`.
 * Lists pending reports and resolves/dismisses them, and can trigger the on-demand
 * brand-standardization job. All writes are RLS/edge-function gated server-side to
 * `is_temper_moderator`, so a stale client role simply fails the write.
 *
 * Deferred (per plan): the flight editor and affiliate-catalog editor (large
 * moderator-only authoring screens of their own).
 */
class ModerationViewModel : ViewModel() {
    private val _state = MutableStateFlow(ModerationUiState())
    val state: StateFlow<ModerationUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = _state.value.copy(isLoading = true)
        viewModelScope.launch {
            runCatching { ModerationRepository.fetchPendingReports() }
                .onSuccess { _state.value = _state.value.copy(isLoading = false, reports = it) }
                .onFailure { _state.value = _state.value.copy(isLoading = false) }
        }
    }

    fun resolve(report: DBReport) = updateStatus(report, "resolved")
    fun dismissReport(report: DBReport) = updateStatus(report, "dismissed")

    private fun updateStatus(report: DBReport, status: String) {
        _state.value = _state.value.copy(reports = _state.value.reports.filterNot { it.id == report.id })
        viewModelScope.launch {
            runCatching { ModerationRepository.updateReportStatus(report.id, status) }.onFailure { load() }
        }
    }

    fun standardizeBrands() {
        if (_state.value.isStandardizing) return
        _state.value = _state.value.copy(isStandardizing = true, statusMessage = null)
        viewModelScope.launch {
            runCatching { DiscoverRepository.runBrandStandardization() }
                .onSuccess { result ->
                    _state.value = _state.value.copy(
                        isStandardizing = false,
                        statusMessage = result.message
                            ?: "Standardized ${result.upserted ?: 0} of ${result.processed ?: 0} brands.",
                    )
                }
                .onFailure {
                    _state.value = _state.value.copy(isStandardizing = false, statusMessage = "Couldn't run standardization.")
                }
        }
    }
}

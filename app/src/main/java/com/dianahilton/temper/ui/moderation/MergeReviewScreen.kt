package com.dianahilton.temper.ui.moderation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dianahilton.temper.data.model.MergeCandidate
import com.dianahilton.temper.data.repo.DiscoverRepository
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

enum class MergePhase { STANDARDIZING, LOADING, READY }

data class MergeReviewUiState(
    val phase: MergePhase = MergePhase.STANDARDIZING,
    val candidates: List<MergeCandidate> = emptyList(),
    val busy: Set<String> = emptySet(),
    val error: String? = null,
)

/**
 * Backs the moderator "Standardize & Review Merges" tool, ported from iOS
 * `MergeReviewView`. On open it runs the brand-standardization job (best-effort —
 * a network/AI failure still shows any existing candidates), then lists likely
 * same-bar pairs the AI didn't merge on its own. All RPCs are moderator-gated
 * server-side.
 */
class MergeReviewViewModel : ViewModel() {
    private val _state = MutableStateFlow(MergeReviewUiState())
    val state: StateFlow<MergeReviewUiState> = _state.asStateFlow()

    init { runAndLoad() }

    private fun runAndLoad() {
        viewModelScope.launch {
            // Best-effort standardization — even if it fails, still show candidates.
            runCatching { DiscoverRepository.runBrandStandardization() }
            _state.value = _state.value.copy(phase = MergePhase.LOADING)
            runCatching { DiscoverRepository.fetchMergeCandidates() }
                .onSuccess { _state.value = _state.value.copy(phase = MergePhase.READY, candidates = it, error = null) }
                .onFailure {
                    _state.value = _state.value.copy(
                        phase = MergePhase.READY, candidates = emptyList(),
                        error = "Couldn't load merge suggestions. Please try again.",
                    )
                }
        }
    }

    /** Merge the other name into [keep] (the canonical name the moderator chose). */
    fun merge(c: MergeCandidate, keep: String) {
        val from = if (keep == c.name_a) c.name_b else c.name_a
        _state.value = _state.value.copy(busy = _state.value.busy + c.id)
        viewModelScope.launch {
            runCatching { DiscoverRepository.mergeBars(c.brand, c.cacao, from, keep) }
                .onSuccess { removeCandidate(c) }
                .onFailure { _state.value = _state.value.copy(busy = _state.value.busy - c.id, error = "Merge failed. Please try again.") }
        }
    }

    /** Mark a pair "not a merge" so it stops being suggested. */
    fun ignore(c: MergeCandidate) {
        _state.value = _state.value.copy(busy = _state.value.busy + c.id)
        viewModelScope.launch {
            runCatching { DiscoverRepository.dismissMerge(c.canon_brand, c.cacao, c.name_a, c.name_b) }
                .onSuccess { removeCandidate(c) }
                .onFailure { _state.value = _state.value.copy(busy = _state.value.busy - c.id, error = "Couldn't dismiss this pair. Please try again.") }
        }
    }

    private fun removeCandidate(c: MergeCandidate) {
        _state.value = _state.value.copy(
            candidates = _state.value.candidates.filterNot { it.id == c.id },
            busy = _state.value.busy - c.id,
            error = null,
        )
    }
}

/**
 * Moderator tool: run AI brand-standardization, then review likely same-bar pairs.
 * The moderator can merge a pair (picking which name stays canonical) or ignore it
 * so it stops being suggested. Ported from iOS `MergeReviewView`.
 */
@Composable
fun MergeReviewScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MergeReviewViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    var mergeTarget by remember { mutableStateOf<MergeCandidate?>(null) }

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg)) {
        GreenTopBar("Review Merges", onBack)
        when (state.phase) {
            MergePhase.STANDARDIZING -> Progress("Standardizing the catalog…")
            MergePhase.LOADING -> Progress("Finding merge suggestions…")
            MergePhase.READY -> if (state.candidates.isEmpty()) {
                EmptyState(state.error)
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            state.error?.let { Text(it, fontSize = 13.sp, color = Temper.colors.orange) }
                            Text(
                                "These look like the same bar logged two ways. Merge to combine their ratings, or ignore to keep them separate.",
                                fontSize = 13.sp, color = Temper.colors.earth,
                            )
                        }
                    }
                    items(state.candidates, key = { it.id }) { c ->
                        MergeCandidateCard(
                            c = c,
                            isBusy = c.id in state.busy,
                            onMerge = { mergeTarget = c },
                            onIgnore = { viewModel.ignore(c) },
                        )
                    }
                }
            }
        }
    }

    mergeTarget?.let { c ->
        AlertDialog(
            onDismissRequest = { mergeTarget = null },
            title = { Text("Keep which name?") },
            text = { Text("The other name will be merged into the one you keep.") },
            confirmButton = {
                TextButton(onClick = { viewModel.merge(c, c.name_a); mergeTarget = null }) { Text(c.name_a) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.merge(c, c.name_b); mergeTarget = null }) { Text(c.name_b) }
            },
        )
    }
}

@Composable
private fun Progress(label: String) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = Temper.colors.green)
        Spacer(Modifier.height(12.dp))
        Text(label, fontSize = 13.sp, color = Temper.colors.earth)
    }
}

@Composable
private fun EmptyState(error: String?) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.CheckCircle, null, tint = Temper.colors.green.copy(alpha = 0.35f), modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        Text("No merge suggestions", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
        Spacer(Modifier.height(4.dp))
        Text(
            "The catalog looks clean. Standardization ran and found no likely duplicate bars.",
            fontSize = 13.sp, color = Temper.colors.earth, textAlign = TextAlign.Center,
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, fontSize = 12.sp, color = Temper.colors.orange, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun MergeCandidateCard(
    c: MergeCandidate,
    isBusy: Boolean,
    onMerge: () -> Unit,
    onIgnore: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "${c.brand.uppercase()}  ·  ${c.cacao}%",
            fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.orange,
        )
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NameSide(c.name_a, c.logged_a, c.rating_a, Modifier.weight(1f))
            Icon(Icons.Filled.SwapHoriz, null, tint = Temper.colors.earth.copy(alpha = 0.5f), modifier = Modifier.size(16.dp).padding(top = 4.dp))
            NameSide(c.name_b, c.logged_b, c.rating_b, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isBusy) Temper.colors.orange.copy(alpha = 0.5f) else Temper.colors.orange)
                    .then(if (isBusy) Modifier else Modifier.noRippleClickable(onMerge))
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isBusy) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                }
                Text("Merge", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Text(
                "Ignore",
                fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Temper.colors.earth, textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Temper.colors.pageBg)
                    .border(1.dp, Temper.colors.border, RoundedCornerShape(10.dp))
                    .then(if (isBusy) Modifier else Modifier.noRippleClickable(onIgnore))
                    .padding(vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun NameSide(name: String, logged: Int, rating: Double?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown, maxLines = 2)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Icon(Icons.Filled.Star, null, tint = Temper.colors.orange, modifier = Modifier.size(8.dp))
                Text(rating?.let { String.format(Locale.US, "%.1f", it) } ?: "—", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange)
            }
            Text("$logged ${if (logged == 1) "rating" else "ratings"}", fontSize = 11.sp, color = Temper.colors.earth)
        }
    }
}

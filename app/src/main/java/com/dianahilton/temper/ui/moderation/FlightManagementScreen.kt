package com.dianahilton.temper.ui.moderation

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dianahilton.temper.data.model.TastingFlight
import com.dianahilton.temper.data.repo.DiscoverRepository
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.absorbPointerInput
import com.dianahilton.temper.ui.theme.noRippleClickable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FlightAdminUiState(
    val isLoading: Boolean = true,
    val flights: List<TastingFlight> = emptyList(),
    val error: Boolean = false,
)

/** Backs the moderator flight list, ported from iOS `FlightManagementView`. Loads drafts
 *  too (moderators edit unpublished flights). */
class FlightAdminViewModel : ViewModel() {
    private val _state = MutableStateFlow(FlightAdminUiState())
    val state: StateFlow<FlightAdminUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = _state.value.copy(isLoading = true, error = false)
        viewModelScope.launch {
            runCatching { DiscoverRepository.fetchTastingFlights(includeDrafts = true) }
                .onSuccess { _state.value = FlightAdminUiState(isLoading = false, flights = it, error = false) }
                .onFailure { _state.value = _state.value.copy(isLoading = false, error = true) }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { runCatching { DiscoverRepository.deleteFlight(id) }.also { load() } }
    }
}

/** Moderator dashboard for curated tasting flights: list, add, edit, delete. */
@Composable
fun FlightManagementScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FlightAdminViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    var editorFlight by remember { mutableStateOf<TastingFlight?>(null) }
    var deleteCandidate by remember { mutableStateOf<TastingFlight?>(null) }

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg)) {
        GreenTopBar("Tasting Flights", onBack = onBack, trailing = {
            Icon(Icons.Filled.Add, "New flight", tint = Color.White, modifier = Modifier.size(24.dp).noRippleClickable { editorFlight = TastingFlight.newDraft() })
        })
        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Temper.colors.green) }
            state.flights.isEmpty() -> Empty(state.error)
            else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.flights, key = { it.id }) { flight ->
                    FlightAdminRow(flight, onEdit = { editorFlight = flight }, onDelete = { deleteCandidate = flight })
                }
            }
        }
    }

    editorFlight?.let { flight ->
        BackHandler(enabled = true) { editorFlight = null }
        FlightEditorScreen(
            flight = flight,
            onClose = { editorFlight = null },
            onSaved = { editorFlight = null; viewModel.load() },
            modifier = Modifier.absorbPointerInput(),
        )
    }

    deleteCandidate?.let { flight ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete flight?") },
            text = { Text("\"${flight.title}\" and its bars will be removed.") },
            confirmButton = { TextButton(onClick = { viewModel.delete(flight.id); deleteCandidate = null }) { Text("Delete", color = Temper.colors.danger) } },
            dismissButton = { TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun FlightAdminRow(flight: TastingFlight, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(14.dp)).noRippleClickable(onEdit).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(flight.title.ifEmpty { "Untitled flight" }, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown)
            Text(flight.statsDescriptor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, color = Temper.colors.earth)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val published = flight.is_published
                Text(
                    if (published) "PUBLISHED" else "DRAFT", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (published) Temper.colors.green else Temper.colors.orange).padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Text("Sort ${flight.sort_order}", fontSize = 11.sp, color = Temper.colors.earth.copy(alpha = 0.7f))
            }
        }
        Icon(Icons.Filled.Close, "Delete", tint = Temper.colors.earth.copy(alpha = 0.5f), modifier = Modifier.size(20.dp).noRippleClickable(onDelete))
    }
}

@Composable
private fun Empty(error: Boolean) {
    Column(Modifier.fillMaxSize().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Filled.Layers, null, tint = Temper.colors.green.copy(alpha = 0.3f), modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        Text(if (error) "Couldn't load flights" else "No flights yet", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
    }
}

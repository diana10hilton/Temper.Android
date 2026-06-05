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
import androidx.compose.material.icons.filled.Link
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
import com.dianahilton.temper.data.model.DBBarAffiliate
import com.dianahilton.temper.data.repo.AffiliateRepository
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.absorbPointerInput
import com.dianahilton.temper.ui.theme.noRippleClickable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.URI
import java.util.Locale

data class AffiliateAdminUiState(
    val isLoading: Boolean = true,
    val affiliates: List<DBBarAffiliate> = emptyList(),
    val error: Boolean = false,
)

/** Backs the moderator affiliate list, ported from iOS `BarAffiliateManagementView`. */
class AffiliateAdminViewModel : ViewModel() {
    private val _state = MutableStateFlow(AffiliateAdminUiState())
    val state: StateFlow<AffiliateAdminUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = _state.value.copy(isLoading = true, error = false)
        viewModelScope.launch {
            runCatching { AffiliateRepository.fetchBarAffiliates() }
                .onSuccess { _state.value = AffiliateAdminUiState(isLoading = false, affiliates = it, error = false) }
                .onFailure { _state.value = _state.value.copy(isLoading = false, error = true) }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { runCatching { AffiliateRepository.deleteBarAffiliate(id) }.also { load() } }
    }
}

private sealed interface AffiliateEdit {
    data object New : AffiliateEdit
    data class Edit(val entry: DBBarAffiliate) : AffiliateEdit
}

/** Moderator dashboard for bar affiliate links: list, add, edit, delete. */
@Composable
fun BarAffiliateManagementScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AffiliateAdminViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    var editor by remember { mutableStateOf<AffiliateEdit?>(null) }
    var deleteCandidate by remember { mutableStateOf<DBBarAffiliate?>(null) }

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg)) {
        GreenTopBar("Bar Affiliates", onBack = onBack, trailing = {
            Icon(Icons.Filled.Add, "New affiliate", tint = Color.White, modifier = Modifier.size(24.dp).noRippleClickable { editor = AffiliateEdit.New })
        })
        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Temper.colors.green) }
            state.affiliates.isEmpty() -> Empty(state.error)
            else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.affiliates, key = { it.id }) { entry ->
                    AffiliateRow(entry, onEdit = { editor = AffiliateEdit.Edit(entry) }, onDelete = { deleteCandidate = entry })
                }
            }
        }
    }

    editor?.let { target ->
        BackHandler(enabled = true) { editor = null }
        AddBarAffiliateScreen(
            editing = (target as? AffiliateEdit.Edit)?.entry,
            onClose = { editor = null },
            onSaved = { editor = null; viewModel.load() },
            modifier = Modifier.absorbPointerInput(),
        )
    }

    deleteCandidate?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete affiliate link?") },
            text = { Text("${entry.brand} ${entry.name} will no longer show a Shop button on Discover.") },
            confirmButton = { TextButton(onClick = { viewModel.delete(entry.id); deleteCandidate = null }) { Text("Delete", color = Temper.colors.danger) } },
            dismissButton = { TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AffiliateRow(entry: DBBarAffiliate, onEdit: () -> Unit, onDelete: () -> Unit) {
    val host = runCatching { URI(entry.affiliate_url).host }.getOrNull()?.takeIf { it.isNotEmpty() } ?: entry.affiliate_url
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(14.dp)).noRippleClickable(onEdit).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (entry.brand.isNotEmpty()) Text(entry.brand.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Temper.colors.orange)
                Text(entry.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (entry.cacao > 0) Text("${entry.cacao}%", fontSize = 12.sp, color = Temper.colors.earth)
                    entry.origin?.takeIf { it.isNotEmpty() }?.let { Text(it, fontSize = 12.sp, color = Temper.colors.earth) }
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (entry.avg_rating > 0) String.format(Locale.US, "%.1f", entry.avg_rating) else "—", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Temper.colors.green)
                Text(if (entry.post_count == 1) "1 RATING" else "${entry.post_count} RATINGS", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth.copy(alpha = 0.7f))
            }
            Icon(Icons.Filled.Close, "Delete", tint = Temper.colors.earth.copy(alpha = 0.5f), modifier = Modifier.size(20.dp).noRippleClickable(onDelete))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.Link, null, tint = Temper.colors.green, modifier = Modifier.size(13.dp))
            Text(host, fontSize = 12.sp, color = Temper.colors.green, maxLines = 1)
            entry.discount_code?.takeIf { it.isNotEmpty() }?.let {
                Text(it, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Temper.colors.orange.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun Empty(error: Boolean) {
    Column(Modifier.fillMaxSize().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Filled.Link, null, tint = Temper.colors.green.copy(alpha = 0.3f), modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        Text(if (error) "Couldn't load affiliates" else "No affiliate links yet", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
        if (!error) {
            Spacer(Modifier.height(4.dp))
            Text("Add one with the + button.", fontSize = 13.sp, color = Temper.colors.earth, textAlign = TextAlign.Center)
        }
    }
}

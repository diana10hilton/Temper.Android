package com.dianahilton.temper.ui.bulk

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WarningAmber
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dianahilton.temper.data.billing.BillingManager
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.ui.addbar.AddBarResult
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.thumbGradient
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.absorbPointerInput
import com.dianahilton.temper.ui.theme.noRippleClickable
import java.util.Locale

/**
 * Batch-add screen, ported from iOS `BulkUploadView`. Pick up to ten photos, optionally
 * run them all through the AI batch identifier (or skip to manual entry), review/edit each
 * as a row, then Save All. Valid entries are handed to [onSubmit] as [AddBarResult]s for
 * the host to persist through the offline-aware save path; [existingBars] drives the
 * duplicate badges + warning.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkUploadScreen(
    existingBars: List<ChocolateBar>,
    onClose: () -> Unit,
    onSubmit: (List<AddBarResult>) -> Unit,
    onRequirePro: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BulkUploadViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val isPro by BillingManager.isPro.collectAsState()
    var editingId by remember { mutableStateOf<String?>(null) }
    var showDuplicateAlert by remember { mutableStateOf(false) }

    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(10),
    ) { uris -> viewModel.onPhotosPicked(context, uris) }
    val addMoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(10),
    ) { uris -> viewModel.appendMore(context, uris) }
    val pickImages = { pickLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    fun doSave() {
        val outcome = viewModel.prepareSave()
        if (outcome.results.isNotEmpty()) onSubmit(outcome.results)
        if (outcome.skippedCount == 0) onClose()
    }

    val hasDuplicates = state.entries.any { duplicateMatch(it, existingBars) != null }

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg)) {
        GreenTopBar("Bulk Upload", onClose)
        when (state.step) {
            BulkUploadUiState.Step.PICK -> PickStep(
                state = state, isPro = isPro,
                onPick = { pickImages() },
                onIdentify = viewModel::identifyBatch,
                onSkip = viewModel::skipToManualEntry,
                onRequirePro = onRequirePro,
            )
            BulkUploadUiState.Step.REVIEW -> ReviewStep(
                state = state, existingBars = existingBars,
                onOpen = { editingId = it },
                onRemove = viewModel::removeEntry,
                onAddMore = { addMoreLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onSave = { if (hasDuplicates) showDuplicateAlert = true else doSave() },
            )
        }
    }

    // Per-entry detail editor, over the review list.
    state.entries.firstOrNull { it.id == editingId }?.let { entry ->
        BulkEntryDetailScreen(
            entry = entry,
            onEntryChange = viewModel::updateEntry,
            onClose = { editingId = null },
            onRequirePro = onRequirePro,
            modifier = Modifier.absorbPointerInput(),
        )
    }

    if (showDuplicateAlert) {
        AlertDialog(
            onDismissRequest = { showDuplicateAlert = false },
            title = { Text("Duplicates Found") },
            text = { Text("Some bars have already been rated. They'll be saved as new tastings.") },
            confirmButton = { TextButton(onClick = { showDuplicateAlert = false; doSave() }) { Text("Save All Anyway") } },
            dismissButton = { TextButton(onClick = { showDuplicateAlert = false }) { Text("Cancel") } },
        )
    }
}

// ── Step 1: pick ──────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickStep(
    state: BulkUploadUiState,
    isPro: Boolean,
    onPick: () -> Unit,
    onIdentify: () -> Unit,
    onSkip: () -> Unit,
    onRequirePro: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        if (state.images.isEmpty()) {
            Icon(Icons.Filled.PhotoLibrary, null, tint = Temper.colors.green, modifier = Modifier.size(48.dp))
            Text(
                "Select one photo for each bar you would like to add",
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown, textAlign = TextAlign.Center,
            )
        } else {
            Text("${state.images.size} photo${if (state.images.size == 1) "" else "s"} selected",
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.images.forEach { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
                    )
                }
            }
        }

        // Pick / change button
        BigButton(
            label = if (state.images.isEmpty()) "Choose Photos" else "Add or Change Photos",
            filled = state.images.isEmpty(),
            onClick = onPick,
        )

        if (state.images.isNotEmpty() && !state.isIdentifying) {
            if (isPro) {
                BigButton("Identify ${state.images.size} Bar${if (state.images.size == 1) "" else "s"}", filled = true, icon = Icons.Filled.AutoAwesome, onClick = onIdentify)
            } else {
                BigButton("Identify with AI", filled = true, icon = Icons.Filled.AutoAwesome, gradient = true, onClick = onRequirePro)
            }
            Text("Continue without AI", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green, modifier = Modifier.noRippleClickable(onSkip))
        }

        if (state.isIdentifying) {
            CircularProgressIndicator(color = Temper.colors.green)
            Text("Identifying ${state.images.size} bar${if (state.images.size == 1) "" else "s"}…", fontSize = 15.sp, color = Temper.colors.earth)
        }

        state.identifyError?.let { err ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Temper.colors.card)
                    .border(1.dp, Temper.colors.orange.copy(alpha = 0.3f), RoundedCornerShape(12.dp)).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.WarningAmber, null, tint = Temper.colors.orange, modifier = Modifier.size(18.dp))
                Text(err, fontSize = 14.sp, color = Temper.colors.brown)
            }
            Text("Try Again", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green, modifier = Modifier.noRippleClickable(onIdentify))
        }
    }
}

@Composable
private fun BigButton(
    label: String,
    filled: Boolean,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    gradient: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = when {
        gradient -> Modifier.background(Brush.horizontalGradient(listOf(Temper.colors.orange, Temper.colors.orangeLight)))
        filled -> Modifier.background(Temper.colors.green)
        else -> Modifier.background(Temper.colors.card).border(1.5.dp, Temper.colors.green, RoundedCornerShape(12.dp))
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).then(bg).noRippleClickable(onClick).padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = if (filled || gradient) Color.White else Temper.colors.green, modifier = Modifier.size(16.dp)); Spacer(Modifier.size(8.dp)) }
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (filled || gradient) Color.White else Temper.colors.green)
    }
}

// ── Step 2: review ────────────────────────────────────────────────────────────

@Composable
private fun ReviewStep(
    state: BulkUploadUiState,
    existingBars: List<ChocolateBar>,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAddMore: () -> Unit,
    onSave: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.TouchApp, null, tint = Temper.colors.green, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Tap a bar to edit all details", fontSize = 13.sp, color = Temper.colors.earth)
                }
            }
            items(state.entries, key = { it.id }) { entry ->
                BulkRow(entry = entry, duplicate = duplicateMatch(entry, existingBars) != null, onOpen = { onOpen(entry.id) }, onRemove = { onRemove(entry.id) })
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Temper.colors.card)
                        .border(1.5.dp, Temper.colors.green.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .noRippleClickable(onAddMore).padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Temper.colors.green, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Add More Bars", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Temper.colors.green)
                }
            }
        }
        // Save All bar
        Column(Modifier.fillMaxWidth().background(Temper.colors.card).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            state.saveError?.let { Text(it, fontSize = 13.sp, color = Temper.colors.danger, modifier = Modifier.padding(bottom = 8.dp)) }
            val enabled = state.entries.isNotEmpty()
            Text(
                "Save All (${state.entries.size})", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(if (enabled) Brush.horizontalGradient(listOf(Temper.colors.orange, Temper.colors.orangeLight)) else Brush.horizontalGradient(listOf(Color.Gray, Color.Gray)))
                    .then(if (enabled) Modifier.noRippleClickable(onSave) else Modifier).padding(vertical = 17.dp),
            )
        }
    }
}

@Composable
private fun BulkRow(entry: BulkEntry, duplicate: Boolean, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Temper.colors.card)
            .border(1.dp, if (entry.isComplete) Temper.colors.border else Temper.colors.orange.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .noRippleClickable(onOpen).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val img = entry.image
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(entry.type.thumbGradient())) {
            if (img != null) Image(bitmap = img.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(entry.brand.ifEmpty { "Unknown Brand" }, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (entry.brand.isEmpty()) Temper.colors.earth else Temper.colors.brown)
            Text(entry.name.ifEmpty { "Unknown Bar" }, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (entry.name.isEmpty()) Temper.colors.earth else Temper.colors.brown, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(entry.type.raw, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Temper.colors.earth).padding(horizontal = 8.dp, vertical = 2.dp))
                Text("★ ${String.format(Locale.US, "%.1f", entry.rating)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange)
                if (entry.origin.isNotEmpty()) Text(entry.origin, fontSize = 11.sp, color = Temper.colors.earth, maxLines = 1)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (duplicate) {
                Text("Duplicate", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Temper.colors.orange).padding(horizontal = 6.dp, vertical = 2.dp))
            } else if (!entry.isComplete) {
                Icon(Icons.Filled.WarningAmber, null, tint = Temper.colors.orange, modifier = Modifier.size(16.dp))
            }
        }
        Icon(Icons.Filled.Close, "Remove", tint = Temper.colors.earth.copy(alpha = 0.5f), modifier = Modifier.size(20.dp).noRippleClickable(onRemove))
    }
}

/** Duplicate match: same brand + name + cacao + inclusions (case-insensitive), like iOS. */
private fun duplicateMatch(entry: BulkEntry, existingBars: List<ChocolateBar>): ChocolateBar? {
    val b = entry.brand.trim().lowercase()
    val n = entry.name.trim().lowercase()
    if (b.isEmpty() || n.isEmpty()) return null
    val cacaoVal = entry.cacao.toIntOrNull() ?: 0
    val inc = entry.inclusions.trim().lowercase()
    return existingBars.firstOrNull {
        it.brand.lowercase() == b && it.name.lowercase() == n && it.cacao == cacaoVal && it.inclusions.trim().lowercase() == inc
    }
}

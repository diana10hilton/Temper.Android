package com.dianahilton.temper.ui.bulk

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dianahilton.temper.data.billing.BillingManager
import com.dianahilton.temper.data.model.BarIdentification
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.repo.BarIdentificationRepository
import com.dianahilton.temper.data.util.uriToBitmap
import com.dianahilton.temper.ui.components.DetailedScoringView
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.PhotoSourceChooser
import com.dianahilton.temper.ui.components.TasteWheelView
import com.dianahilton.temper.ui.components.TemperTextField
import com.dianahilton.temper.ui.components.allFlavorNotes
import com.dianahilton.temper.ui.components.createCameraImageUri
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.cardStyle
import com.dianahilton.temper.ui.theme.noRippleClickable
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val MEDIUM_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

/**
 * Full editor for one bar in the bulk batch, ported from iOS `BulkEntryDetailView` — a
 * flat-scroll form (photos, optional per-bar AI re-identify, all the tasting fields). It
 * edits a local draft and commits back via [onEntryChange] when the user leaves, so the
 * heavy TasteWheel/scoring views don't recompute on every keystroke.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BulkEntryDetailScreen(
    entry: BulkEntry,
    onEntryChange: (BulkEntry) -> Unit,
    onClose: () -> Unit,
    onRequirePro: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPro by BillingManager.isPro.collectAsState()
    var draft by remember(entry.id) { mutableStateOf(entry) }
    val commit = { onEntryChange(draft); onClose() }
    BackHandler(enabled = true) { commit() }

    var showChooser by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var isIdentifying by remember { mutableStateOf(false) }
    var identifyError by remember { mutableStateOf<String?>(null) }
    var identifyResult by remember { mutableStateOf<BarIdentification?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun addPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val decoded = uris.mapNotNull { uriToBitmap(context, it) }
            if (decoded.isEmpty()) return@launch
            var d = draft
            var rest = decoded
            if (d.image == null) { d = d.copy(image = rest.first()); rest = rest.drop(1) }
            val room = (5 - d.photoCount).coerceAtLeast(0)
            if (room > 0 && rest.isNotEmpty()) d = d.copy(additionalPhotos = d.additionalPhotos + rest.take(room))
            draft = d
        }
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(5),
    ) { uris -> addPhotos(uris) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) pendingCameraUri?.let { addPhotos(listOf(it)) }
    }

    fun runIdentify() {
        val img = draft.image ?: return
        if (isIdentifying) return
        isIdentifying = true; identifyError = null
        scope.launch {
            runCatching { BarIdentificationRepository.identifyBar(img) }
                .onSuccess { r ->
                    isIdentifying = false
                    if (r.brand.isBlank() && r.name.isBlank()) {
                        identifyError = "Couldn't identify a chocolate bar in this photo. Try a clearer image of the packaging."
                    } else identifyResult = r
                }
                .onFailure {
                    isIdentifying = false
                    identifyError = "Couldn't identify this photo. Please try a different image, or check your connection."
                }
        }
    }

    fun applyIdentification(r: BarIdentification) {
        var d = draft
        if (r.brand.isNotEmpty()) d = d.copy(brand = r.brand.take(200))
        if (r.name.isNotEmpty()) d = d.copy(name = r.name.take(200))
        if (r.origin.isNotEmpty()) d = d.copy(origin = r.origin.take(100))
        r.cacaoPercentage?.let { d = d.copy(cacao = it.coerceIn(0, 100).toString()) }
        r.chocolateType?.let { d = d.copy(type = ChocolateType.fromRaw(it)) }
        d = d.copy(tastingNotes = d.tastingNotes + r.tastingNotes.filter { it in allFlavorNotes })
        if (r.inclusions.isNotEmpty()) d = d.copy(inclusions = r.inclusions.take(200))
        if (r.makerOrigin.isNotEmpty()) d = d.copy(makerOrigin = r.makerOrigin.take(100))
        draft = d
        identifyResult = null
    }

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg).imePadding()) {
        GreenTopBar("Edit Bar Details", onBack = commit)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PhotoBlock(
                draft = draft,
                onTapAdd = { showChooser = true },
                onRemoveMain = {
                    draft = if (draft.additionalPhotos.isNotEmpty()) {
                        draft.copy(image = draft.additionalPhotos.first(), additionalPhotos = draft.additionalPhotos.drop(1))
                    } else draft.copy(image = null)
                },
                onRemoveExtra = { bmp -> draft = draft.copy(additionalPhotos = draft.additionalPhotos.filterNot { it === bmp }) },
            )

            if (draft.image != null) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Temper.colors.green)
                        .noRippleClickable { if (isPro) runIdentify() else onRequirePro() }
                        .padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isIdentifying) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    else Icon(Icons.Filled.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isIdentifying) "Identifying…" else "Identify Bar", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }

            Field("Brand (Required)") { TemperTextField("e.g. Amedei", draft.brand, { draft = draft.copy(brand = it.take(200)) }) }
            Field("Bar Name (Required)") { TemperTextField("e.g. Chuao", draft.name, { draft = draft.copy(name = it.take(200)) }) }

            // Date row
            Row(
                Modifier.fillMaxWidth().cardStyle().noRippleClickable { showDatePicker = true },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Filled.CalendarToday, null, tint = Temper.colors.green, modifier = Modifier.size(16.dp))
                Text("Tried", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
                Text(dateDisplay(draft.dateMillis), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Filled.ChevronRight, null, tint = Temper.colors.green, modifier = Modifier.size(16.dp))
            }

            // Public toggle
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Share to community", fontSize = 13.sp, color = Temper.colors.earth, modifier = Modifier.weight(1f))
                Switch(
                    checked = draft.isPublic, onCheckedChange = { draft = draft.copy(isPublic = it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = Temper.colors.green),
                )
            }

            Field("Chocolate Type") { TypeSegments(draft.type) { draft = draft.copy(type = it) } }
            Field("Cacao %") { TemperTextField("e.g. 70", draft.cacao, { s -> val digits = s.filter(Char::isDigit); draft = draft.copy(cacao = if ((digits.toIntOrNull() ?: 0) > 100) "100" else digits) }, keyboardType = KeyboardType.Number) }
            Field("Inclusions") { TemperTextField("e.g. sea salt, almonds", draft.inclusions, { draft = draft.copy(inclusions = it.take(200)) }) }
            Field("Bean Origin") { TemperTextField("e.g. Peru", draft.origin, { draft = draft.copy(origin = it.take(100)) }) }
            Field("Region") { TemperTextField("e.g. Chuao", draft.region, { draft = draft.copy(region = it.take(100)) }) }
            Field("Maker Origin") { TemperTextField("e.g. Italy", draft.makerOrigin, { draft = draft.copy(makerOrigin = it.take(100)) }) }

            Field("Rating") {
                DetailedScoringView(
                    look = draft.scoreLook, onLook = { draft = draft.copy(scoreLook = it) },
                    aroma = draft.scoreAroma, onAroma = { draft = draft.copy(scoreAroma = it) },
                    flavor = draft.scoreFlavor, onFlavor = { draft = draft.copy(scoreFlavor = it) },
                    texture = draft.scoreTexture, onTexture = { draft = draft.copy(scoreTexture = it) },
                    finish = draft.scoreFinish, onFinish = { draft = draft.copy(scoreFinish = it) },
                    overall = draft.rating, onOverall = { draft = draft.copy(rating = it) },
                )
            }
            Field("Tasting Notes") {
                TasteWheelView(
                    selectedNotes = draft.tastingNotes,
                    onToggle = { note -> draft = draft.copy(tastingNotes = if (note in draft.tastingNotes) draft.tastingNotes - note else draft.tastingNotes + note) },
                )
            }
            Field("Notes") {
                TemperTextField("Your impressions…", draft.notes, { draft = draft.copy(notes = it.take(5000)) }, singleLine = false, minLines = 3)
            }

            Spacer(Modifier.height(4.dp))
            Text(
                "Done", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Temper.colors.green).noRippleClickable(commit).padding(vertical = 17.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }

    if (showChooser) {
        PhotoSourceChooser(
            onTakePhoto = { showChooser = false; val u = createCameraImageUri(context); pendingCameraUri = u; cameraLauncher.launch(u) },
            onChooseLibrary = { showChooser = false; pickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onDismiss = { showChooser = false },
        )
    }
    if (showDatePicker) {
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = draft.dateMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis()
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { draft = draft.copy(dateMillis = it) }
                    showDatePicker = false
                }) { Text("Done") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } },
        ) { DatePicker(state = dateState) }
    }
    identifyResult?.let { r ->
        AlertDialog(
            onDismissRequest = { identifyResult = null },
            title = { Text("Identified Bar") },
            text = { Text(identifyText(r)) },
            confirmButton = { TextButton(onClick = { applyIdentification(r) }) { Text("Apply") } },
            dismissButton = { TextButton(onClick = { identifyResult = null }) { Text("Cancel") } },
        )
    }
    identifyError?.let { err ->
        AlertDialog(
            onDismissRequest = { identifyError = null },
            title = { Text("Couldn't Identify") },
            text = { Text(err) },
            confirmButton = { TextButton(onClick = { identifyError = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun PhotoBlock(
    draft: BulkEntry,
    onTapAdd: () -> Unit,
    onRemoveMain: () -> Unit,
    onRemoveExtra: (android.graphics.Bitmap) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PHOTO", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.green)
            Spacer(Modifier.weight(1f))
            if (draft.canAddMorePhotos()) {
                Row(
                    Modifier.clip(CircleShape).background(Temper.colors.card)
                        .border(0.5.dp, Temper.colors.green.copy(alpha = 0.35f), CircleShape)
                        .noRippleClickable(onTapAdd).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Add more", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green)
                    Text("${draft.photoCount}/5", fontSize = 10.sp, color = Temper.colors.earth.copy(alpha = 0.75f))
                }
            }
        }
        val border = Temper.colors.border
        Box(
            Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(16.dp)).background(Temper.colors.card)
                .then(
                    if (draft.image == null) Modifier.drawBehind {
                        drawRoundRect(color = border, cornerRadius = CornerRadius(16.dp.toPx()),
                            style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))))
                    } else Modifier,
                )
                .clickable(onClick = onTapAdd),
            contentAlignment = Alignment.Center,
        ) {
            val img = draft.image
            if (img != null) {
                Image(bitmap = img.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.PhotoCamera, null, tint = Temper.colors.green.copy(alpha = 0.4f), modifier = Modifier.size(32.dp))
                    Text("Tap to add photos", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green)
                }
            }
            if (draft.additionalPhotos.isNotEmpty()) {
                Row(Modifier.align(Alignment.BottomStart).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    draft.additionalPhotos.forEach { bmp ->
                        Box(contentAlignment = Alignment.TopEnd) {
                            Image(
                                bitmap = bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).border(1.5.dp, Color.White, RoundedCornerShape(8.dp)),
                            )
                            Icon(
                                Icons.Filled.Close, "Remove photo", tint = Color.White,
                                modifier = Modifier.size(16.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).noRippleClickable { onRemoveExtra(bmp) }.padding(2.dp),
                            )
                        }
                    }
                }
            }
            if (img != null) {
                Text(
                    "Remove", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = 0.5f)).noRippleClickable(onRemoveMain).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun Field(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.green)
        content()
    }
}

@Composable
private fun TypeSegments(selected: ChocolateType, onSelect: (ChocolateType) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Temper.colors.border, RoundedCornerShape(10.dp)),
    ) {
        ChocolateType.entries.forEach { t ->
            val active = selected == t
            Text(
                t.raw, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                color = if (active) Color.White else Temper.colors.earth,
                modifier = Modifier.weight(1f).background(if (active) Temper.colors.green else Temper.colors.card).noRippleClickable { onSelect(t) }.padding(vertical = 10.dp),
            )
        }
    }
}

private fun dateDisplay(millis: Long): String {
    val d = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    return if (d == LocalDate.now()) "Today" else d.format(MEDIUM_DAY)
}

private fun identifyText(r: BarIdentification): String = buildList {
    if (r.brand.isNotEmpty()) add("Brand: ${r.brand}")
    if (r.name.isNotEmpty()) add("Name: ${r.name}")
    r.cacaoPercentage?.let { add("Cacao: $it%") }
    r.chocolateType?.let { add("Type: ${it.replaceFirstChar { c -> c.uppercase() }}") }
    if (r.origin.isNotEmpty()) add("Origin: ${r.origin}")
    if (r.tastingNotes.isNotEmpty()) add("Notes: ${r.tastingNotes.joinToString(", ")}")
}.joinToString("\n").ifEmpty { "Apply the identified details to this bar?" }

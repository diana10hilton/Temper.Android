package com.dianahilton.temper.ui.addbar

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.WarningAmber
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.billing.BillingManager
import com.dianahilton.temper.data.model.BarIdentification
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.ui.components.DetailedScoringView
import com.dianahilton.temper.ui.components.TasteWheelView
import com.dianahilton.temper.ui.components.TemperTextField
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.cardStyle
import com.dianahilton.temper.ui.theme.noRippleClickable
import com.dianahilton.temper.ui.theme.temperGreenGradient
import java.time.Instant
import java.time.ZoneOffset
import androidx.compose.ui.text.input.KeyboardType
import android.net.Uri
import com.dianahilton.temper.ui.components.PhotoSourceChooser
import com.dianahilton.temper.ui.components.createCameraImageUri

/**
 * The Add/Edit screen, ported from iOS `AddBarView`. New entries (and a
 * wishlist→tried promotion) use the multi-step wizard; edits use a single
 * scrolling form. State + behaviour live in [AddBarViewModel]; the actual save is
 * handed back via [onSubmit] so it runs on a longer-lived scope (the screen
 * dismisses immediately, like the iOS sheet).
 *
 * The "Identify Bar" (AI) action and the Pro-upgrade hooks are deliberately left
 * out here — they arrive in slices 4h and 4i.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddBarScreen(
    request: AddBarRequest,
    existingBars: List<ChocolateBar>,
    onClose: () -> Unit,
    onSubmit: (AddBarResult) -> Unit,
    modifier: Modifier = Modifier,
    onRequirePro: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val vm = remember(request) { AddBarViewModel(request, existingBars, scope) }
    val context = LocalContext.current

    val pickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(5),
    ) { uris -> vm.onPhotosPicked(context, uris) }
    val launchPicker = {
        pickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    // Camera capture (iOS "Take Photo"): hand the system camera app a FileProvider URI
    // to write into, then feed the result through the same decode path as the gallery
    // picker. TakePicture delegates to the camera app, so no CAMERA permission is needed.
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) pendingCameraUri?.let { vm.onPhotosPicked(context, listOf(it)) }
    }
    val launchCamera = {
        val uri = createCameraImageUri(context)
        pendingCameraUri = uri
        cameraLauncher.launch(uri)
    }
    // Which source the "add photo" affordance opens — iOS shows a Take Photo / Choose
    // from Library action sheet; this drives the equivalent bottom-sheet chooser.
    var showPhotoChooser by remember { mutableStateOf(false) }
    val onAddPhoto = { showPhotoChooser = true }
    val submitAndClose: (AddBarResult?) -> Unit = { result -> result?.let { onSubmit(it); onClose() } }

    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = vm.dateMillis,
        selectableDates = PastOrPresent,
    )
    // Keep the VM's day in sync with the picker selection.
    LaunchedEffect(dateState.selectedDateMillis) {
        dateState.selectedDateMillis?.let(vm::updateDateMillis)
    }

    Column(
        modifier
            .fillMaxSize()
            .background(Temper.colors.pageBg)
            .imePadding(),
    ) {
        AddBarTopBar(vm = vm, onClose = onClose)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (vm.usesWizard) {
                WizardBody(vm, dateState, onAddPhoto, onRequirePro, onPrimary = { submitAndClose(vm.primaryAction()) })
            } else {
                SingleScreenBody(vm, dateState, onAddPhoto, onRequirePro, onSave = { submitAndClose(vm.build()) })
            }
            if (vm.showDuplicatePopup) {
                DuplicatePopup(
                    match = vm.duplicateMatch!!,
                    onUpdateExisting = vm::updateExisting,
                    onLogNew = vm::dismissDuplicate,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                )
            }
        }
    }

    if (vm.showMissingInfo) {
        AlertDialog(
            onDismissRequest = vm::dismissMissingInfo,
            confirmButton = { TextButton(onClick = vm::dismissMissingInfo) { Text("OK") } },
            title = { Text("Missing Info") },
            text = { Text("Please enter a Brand and Bar Name.") },
        )
    }
    vm.identifyError?.let { err ->
        AlertDialog(
            onDismissRequest = vm::dismissIdentifyError,
            confirmButton = { TextButton(onClick = vm::dismissIdentifyError) { Text("OK") } },
            title = { Text("Couldn't Identify") },
            text = { Text(err) },
        )
    }
    vm.identifyResult?.let { result ->
        BarIdentifySheet(
            result = result,
            onApply = { vm.applyIdentification(result) },
            onDismiss = vm::dismissIdentifyResult,
        )
    }
    if (showPhotoChooser) {
        PhotoSourceChooser(
            onTakePhoto = { showPhotoChooser = false; launchCamera() },
            onChooseLibrary = { showPhotoChooser = false; launchPicker() },
            onDismiss = { showPhotoChooser = false },
        )
    }
}


// ── AI identification review sheet ───────────────────────────────────────────

@Composable
private fun BarIdentifySheet(result: BarIdentification, onApply: () -> Unit, onDismiss: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).noRippleClickable(onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(24.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Temper.colors.card)
                .border(1.dp, Temper.colors.border, RoundedCornerShape(16.dp))
                .noRippleClickable { }
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.AutoAwesome, null, tint = Temper.colors.green, modifier = Modifier.size(18.dp))
                Text("AI Identification", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown)
            }
            Text("Review the detected details, then apply them to the form.", fontSize = 13.sp, color = Temper.colors.earth)

            IdentifyRow("Brand", result.brand)
            IdentifyRow("Bar Name", result.name)
            if (result.origin.isNotEmpty()) IdentifyRow("Origin", result.origin)
            result.cacaoPercentage?.let { IdentifyRow("Cacao", "$it%") }
            result.chocolateType?.let { IdentifyRow("Type", it.replaceFirstChar { c -> c.uppercase() }) }
            if (result.inclusions.isNotEmpty()) IdentifyRow("Inclusions", result.inclusions)
            if (result.makerOrigin.isNotEmpty()) IdentifyRow("Maker", result.makerOrigin)
            if (result.tastingNotes.isNotEmpty()) IdentifyRow("Notes", result.tastingNotes.joinToString(", "))

            Text(
                "Apply to Form",
                fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Temper.colors.green)
                    .noRippleClickable(onApply)
                    .padding(vertical = 14.dp),
            )
            Text(
                "Cancel",
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().noRippleClickable(onDismiss).padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun IdentifyRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.green)
        Spacer(Modifier.width(12.dp))
        Text(value, fontSize = 14.sp, color = Temper.colors.brown, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
    }
}

// ── Top bar (green, close button, wizard step dots) ──────────────────────────

@Composable
private fun AddBarTopBar(vm: AddBarViewModel, onClose: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(temperGreenGradient())
            .statusBarsPadding()
            .height(52.dp),
    ) {
        Icon(
            Icons.Filled.Close,
            contentDescription = "Close",
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 12.dp)
                .size(26.dp)
                .noRippleClickable(onClose),
        )
        if (vm.usesWizard) {
            Row(
                Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(vm.totalWizardSteps) { i ->
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (i <= vm.step) Color.White else Color.White.copy(alpha = 0.35f)),
                    )
                }
            }
        } else {
            Text(
                if (vm.saveToTried) "Edit Bar" else "Edit Wishlist",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

// ── Wizard body (scroll + sticky footer) ─────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WizardBody(
    vm: AddBarViewModel,
    dateState: androidx.compose.material3.DatePickerState,
    onAddPhoto: () -> Unit,
    onRequirePro: () -> Unit,
    onPrimary: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (vm.step) {
                0 -> {
                    StepHeader(vm.step, if (vm.saveToTried) "Log a Bar" else "Add to Wishlist")
                    PhotoSection(vm, onAddPhoto, onRequirePro)
                    TextFormField("Brand (Required)", "e.g. Amedei", vm.brand, vm::updateBrand)
                    TextFormField("Bar Name (Required)", "e.g. Chuao", vm.name, vm::updateName)
                    if (vm.saveToTried) {
                        DateRow(vm, dateState)
                        CompactPublicToggle(vm)
                    }
                }
                1 -> {
                    StepHeader(vm.step, "Add Details")
                    DetailFields(vm)
                }
                2 -> {
                    StepHeader(vm.step, "Score the Bar")
                    ScoringPanel(vm)
                }
                else -> {
                    StepHeader(vm.step, "Add Tasting Notes")
                    TasteWheelView(selectedNotes = vm.selectedTags, onToggle = vm::toggleTag, modifier = Modifier.fillMaxWidth())
                    FormField("Notes") { NotesBox(vm) }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        WizardFooter(vm, onPrimary = onPrimary, onBack = vm::goBack)
    }
}

// ── Single-screen edit body ──────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleScreenBody(
    vm: AddBarViewModel,
    dateState: androidx.compose.material3.DatePickerState,
    onAddPhoto: () -> Unit,
    onRequirePro: () -> Unit,
    onSave: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        PhotoSection(vm, onAddPhoto, onRequirePro)
        TextFormField("Brand (Required)", "e.g. Amedei", vm.brand, vm::updateBrand)
        TextFormField("Bar Name (Required)", "e.g. Chuao", vm.name, vm::updateName)
        if (vm.saveToTried) FormField("Rating") { ScoringPanel(vm) }
        FormField("Chocolate Type") { TypePicker(vm) }
        DetailFieldsBody(vm)
        if (vm.saveToTried) {
            FormField("Date Tried") {
                Box(Modifier.fillMaxWidth().cardStyle()) { DatePicker(state = dateState, title = null, headline = null, showModeToggle = false) }
            }
            FormField("Tasting Notes") {
                TasteWheelView(selectedNotes = vm.selectedTags, onToggle = vm::toggleTag, modifier = Modifier.fillMaxWidth())
            }
            FormField("Notes") { NotesBox(vm) }
            FormField("Community Feed") { PublicToggleCard(vm) }
        }
        SaveButton(vm, onSave)
        Spacer(Modifier.height(40.dp))
    }
}

/** Type + cacao + inclusions + origin + region + maker (wizard "details" step). */
@Composable
private fun DetailFields(vm: AddBarViewModel) {
    FormField("Chocolate Type") { TypePicker(vm) }
    DetailFieldsBody(vm)
}

@Composable
private fun DetailFieldsBody(vm: AddBarViewModel) {
    TextFormField("Cacao %", "e.g. 70", vm.cacao, vm::updateCacao, keyboardType = KeyboardType.Number)
    TextFormField("Inclusions", "e.g. sea salt, almonds", vm.inclusions, vm::updateInclusions)
    TextFormField("Bean Origin", "e.g. Peru", vm.origin, vm::updateOrigin)
    TextFormField("Region", "e.g. Chuao", vm.region, vm::updateRegion)
    TextFormField("Maker Origin", "e.g. Italy", vm.makerOrigin, vm::updateMakerOrigin)
}

@Composable
private fun ScoringPanel(vm: AddBarViewModel) {
    DetailedScoringView(
        look = vm.scoreLook, onLook = vm::updateScoreLook,
        aroma = vm.scoreAroma, onAroma = vm::updateScoreAroma,
        flavor = vm.scoreFlavor, onFlavor = vm::updateScoreFlavor,
        texture = vm.scoreTexture, onTexture = vm::updateScoreTexture,
        finish = vm.scoreFinish, onFinish = vm::updateScoreFinish,
        overall = vm.rating, onOverall = vm::updateRating,
        modifier = Modifier.fillMaxWidth(),
    )
}

// ── Step header / labels / fields ────────────────────────────────────────────

@Composable
private fun StepHeader(step: Int, title: String) {
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "STEP ${step + 1}",
            fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
            color = Temper.colors.green,
        )
        Text(
            title,
            fontSize = 26.sp, fontWeight = FontWeight.Bold,
            color = Temper.colors.brown, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text.uppercase(),
        fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        color = Temper.colors.green,
    )
}

@Composable
private fun FormField(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FieldLabel(label)
        content()
    }
}

@Composable
private fun TextFormField(
    label: String,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    FormField(label) {
        TemperTextField(
            placeholder = placeholder,
            value = value,
            onValueChange = onValueChange,
            keyboardType = keyboardType,
        )
    }
}

// ── Photo section ────────────────────────────────────────────────────────────

@Composable
private fun PhotoSection(vm: AddBarViewModel, onAddPhoto: () -> Unit, onRequirePro: () -> Unit) {
    val isPro by BillingManager.isPro.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FieldLabel("Photo")
            Spacer(Modifier.weight(1f))
            if (vm.canAddMorePhotos()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Temper.colors.card)
                        .border(0.5.dp, Temper.colors.green.copy(alpha = 0.35f), CircleShape)
                        .noRippleClickable(onAddPhoto)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("Add more", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green)
                    Text(vm.photoCountLabel(), fontSize = 10.sp, color = Temper.colors.earth.copy(alpha = 0.75f))
                }
            }
        }

        val showImage = vm.mainImage != null
        val showUrl = vm.mainImage == null && vm.mainPhotoURL != null && !vm.photoRemoved
        val border = Temper.colors.border
        Box(
            Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Temper.colors.card)
                .then(
                    if (!showImage && !showUrl) {
                        Modifier.drawBehind {
                            drawRoundRect(
                                color = border,
                                cornerRadius = CornerRadius(16.dp.toPx()),
                                style = Stroke(
                                    width = 2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())),
                                ),
                            )
                        }
                    } else Modifier,
                )
                .clickable(onClick = onAddPhoto),
            contentAlignment = Alignment.Center,
        ) {
            when {
                showImage -> Image(
                    bitmap = vm.mainImage!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                showUrl -> AsyncImage(
                    model = vm.mainPhotoURL,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                else -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.PhotoCamera, null, tint = Temper.colors.green.copy(alpha = 0.4f), modifier = Modifier.size(32.dp))
                    Text("Tap to add photos", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green)
                }
            }

            // Extra thumbnails (bottom-leading).
            if (vm.extraPhotoURLs.isNotEmpty() || vm.extraImages.isNotEmpty()) {
                Row(
                    Modifier.align(Alignment.BottomStart).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    vm.extraPhotoURLs.forEach { url ->
                        ExtraThumb(url = url, bitmap = null) { vm.removeExtraURL(url) }
                    }
                    vm.extraImages.forEach { bmp ->
                        ExtraThumb(url = null, bitmap = bmp.asImageBitmap()) { vm.removeExtraImage(bmp) }
                    }
                }
            }

            // Remove pill (bottom-trailing) when a hero exists.
            if (showImage || showUrl) {
                Text(
                    "Remove",
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .noRippleClickable(vm::removeMain)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        vm.photoLoadError?.let { err ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Temper.colors.card)
                    .border(1.dp, Temper.colors.orange.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.WarningAmber, null, tint = Temper.colors.orange, modifier = Modifier.size(14.dp))
                Text(err, fontSize = 13.sp, color = Temper.colors.brown)
            }
        }

        // AI "Identify Bar" — offered once a fresh hero photo is present.
        if (vm.canIdentify) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Temper.colors.green)
                    .noRippleClickable { if (isPro) vm.runIdentify() else onRequirePro() }
                    .padding(vertical = 13.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (vm.isIdentifying) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                } else {
                    Icon(Icons.Filled.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(if (vm.isIdentifying) "Identifying…" else "Identify Bar", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

@Composable
private fun ExtraThumb(url: String?, bitmap: androidx.compose.ui.graphics.ImageBitmap?, onRemove: () -> Unit) {
    Box(contentAlignment = Alignment.TopEnd) {
        val thumbMod = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(1.5.dp, Color.White, RoundedCornerShape(8.dp))
        if (bitmap != null) {
            Image(bitmap = bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = thumbMod)
        } else if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = thumbMod)
        }
        Icon(
            Icons.Filled.Close,
            contentDescription = "Remove photo",
            tint = Color.White,
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.6f))
                .noRippleClickable(onRemove)
                .padding(2.dp),
        )
    }
}

// ── Pickers / toggles ────────────────────────────────────────────────────────

@Composable
private fun TypePicker(vm: AddBarViewModel) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, Temper.colors.border, RoundedCornerShape(10.dp)),
    ) {
        ChocolateType.entries.forEach { t ->
            val active = vm.type == t
            Text(
                t.raw,
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = if (active) Color.White else Temper.colors.earth,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .background(if (active) Temper.colors.green else Temper.colors.card)
                    .noRippleClickable { vm.updateType(t) }
                    .padding(vertical = 10.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRow(vm: AddBarViewModel, dateState: androidx.compose.material3.DatePickerState) {
    var showDialog by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().cardStyle().noRippleClickable { showDialog = true },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Filled.CalendarToday, null, tint = Temper.colors.green, modifier = Modifier.size(18.dp))
        Text("Tried", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
        Text(vm.dateDisplay, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange)
        Spacer(Modifier.weight(1f))
        Icon(Icons.Filled.ChevronRight, null, tint = Temper.colors.green, modifier = Modifier.size(18.dp))
    }
    if (showDialog) {
        DatePickerDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = { TextButton(onClick = { showDialog = false }) { Text("Done") } },
        ) {
            DatePicker(state = dateState, showModeToggle = false)
        }
    }
}

@Composable
private fun CompactPublicToggle(vm: AddBarViewModel) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Filled.Group, null, tint = Temper.colors.earth.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
        Text("Share to community", fontSize = 13.sp, color = Temper.colors.earth)
        Spacer(Modifier.weight(1f))
        Switch(
            checked = vm.isPublic,
            onCheckedChange = vm::updatePublic,
            colors = SwitchDefaults.colors(checkedTrackColor = Temper.colors.green),
        )
    }
}

@Composable
private fun PublicToggleCard(vm: AddBarViewModel) {
    Row(
        Modifier.fillMaxWidth().cardStyle(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Share on Community Feed", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
            Text("Visible to all Temper users", fontSize = 12.sp, color = Temper.colors.earth)
        }
        Switch(
            checked = vm.isPublic,
            onCheckedChange = vm::updatePublic,
            colors = SwitchDefaults.colors(checkedTrackColor = Temper.colors.green),
        )
    }
}

@Composable
private fun NotesBox(vm: AddBarViewModel) {
    TemperTextField(
        placeholder = "Tasting notes, pairing ideas, where you bought it…",
        value = vm.notes,
        onValueChange = vm::updateNotes,
        singleLine = false,
        minLines = 4,
    )
}

// ── Save controls ────────────────────────────────────────────────────────────

@Composable
private fun SaveButton(vm: AddBarViewModel, onSave: () -> Unit) {
    val gradient = if (vm.saveToTried) {
        Brush.horizontalGradient(listOf(Temper.colors.orange, Temper.colors.orangeLight))
    } else {
        Brush.horizontalGradient(listOf(Temper.colors.green, Temper.colors.greenDark))
    }
    val label = if (vm.isEditing) "Save Changes" else if (vm.saveToTried) "Save to Tried" else "Save to Wishlist"
    Text(
        label,
        fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(gradient)
            .noRippleClickable(onSave)
            .padding(vertical = 17.dp),
    )
}

@Composable
private fun WizardFooter(vm: AddBarViewModel, onPrimary: () -> Unit, onBack: () -> Unit) {
    val isSaveStep = vm.step == 3 || (vm.step == 1 && !vm.saveToTried)
    val label = when (vm.step) {
        0 -> "Continue"
        1 -> if (vm.saveToTried) "Continue" else "Save to Wishlist"
        2 -> "Continue"
        else -> if (vm.isEditing) "Save Changes" else "Save to Tried"
    }
    val gradient = if (isSaveStep) {
        Brush.horizontalGradient(listOf(Temper.colors.orange, Temper.colors.orangeLight))
    } else {
        Brush.horizontalGradient(listOf(Temper.colors.green, Temper.colors.greenDark))
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(Temper.colors.pageBg),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Temper.colors.border))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 16.dp)
                .navigationBarsPadding(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (vm.step != 0) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Temper.colors.card)
                        .border(1.dp, Temper.colors.border, RoundedCornerShape(16.dp))
                        .noRippleClickable(onBack)
                        .padding(horizontal = 18.dp, vertical = 17.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Filled.ChevronLeft, null, tint = Temper.colors.green, modifier = Modifier.size(18.dp))
                    Text("Back", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Temper.colors.green)
                }
            }
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(gradient)
                    .noRippleClickable(onPrimary)
                    .padding(vertical = 17.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.width(8.dp))
                Icon(
                    if (isSaveStep) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward,
                    null, tint = Color.White, modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

// ── Duplicate popup ──────────────────────────────────────────────────────────

@Composable
private fun DuplicatePopup(
    match: ChocolateBar,
    onUpdateExisting: () -> Unit,
    onLogNew: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.WarningAmber, null, tint = Temper.colors.orange, modifier = Modifier.size(16.dp))
            Text("You've already rated this bar", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown)
            Spacer(Modifier.weight(1f))
            Icon(
                Icons.Filled.Close, "Dismiss", tint = Temper.colors.earth,
                modifier = Modifier.size(22.dp).noRippleClickable(onLogNew).padding(4.dp),
            )
        }
        Text("${match.brand} — ${match.name}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Update Existing",
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Temper.colors.green)
                    .noRippleClickable(onUpdateExisting)
                    .padding(vertical = 9.dp),
            )
            Text(
                "Log New Tasting",
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Temper.colors.green, textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Temper.colors.card)
                    .border(1.dp, Temper.colors.green, RoundedCornerShape(8.dp))
                    .noRippleClickable(onLogNew)
                    .padding(vertical = 9.dp),
            )
        }
    }
}

// Disallow picking a future tasting date (iOS `in: ...Date()`).
@OptIn(ExperimentalMaterial3Api::class)
private val PastOrPresent = object : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long): Boolean =
        utcTimeMillis <= System.currentTimeMillis()

    override fun isSelectableYear(year: Int): Boolean =
        year <= Instant.now().atZone(ZoneOffset.UTC).year
}

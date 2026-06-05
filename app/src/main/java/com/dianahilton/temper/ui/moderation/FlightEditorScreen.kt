package com.dianahilton.temper.ui.moderation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.model.TastingFlight
import com.dianahilton.temper.data.model.TastingFlightItem
import com.dianahilton.temper.data.repo.DiscoverRepository
import com.dianahilton.temper.data.repo.PhotoRepository
import com.dianahilton.temper.data.util.uriToBitmap
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.PhotoSourceChooser
import com.dianahilton.temper.ui.components.SectionLabel
import com.dianahilton.temper.ui.components.TemperTextField
import com.dianahilton.temper.ui.components.createCameraImageUri
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable
import kotlinx.coroutines.launch

/**
 * Moderator editor for one curated tasting flight, ported from iOS `FlightEditorView`:
 * title, description, optional hero banner, publish + sort, the "Shop the flight" bundle
 * metadata, and the list of bars (items). Save composes
 * [DiscoverRepository.upsertFlight] + [DiscoverRepository.replaceFlightItems] + the hero
 * upload. Per-item photos are deferred (the Discover card falls back to placeholder tiles).
 */
@Composable
fun FlightEditorScreen(
    flight: TastingFlight,
    onClose: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(flight) }
    var items by remember {
        mutableStateOf(flight.items.ifEmpty { listOf(TastingFlightItem.newDraft(flight.id, 0)) })
    }
    var heroImage by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var heroRemoved by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showChooser by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun setHero(uri: Uri?) {
        if (uri == null) return
        scope.launch { uriToBitmap(context, uri)?.let { heroImage = it; heroRemoved = false } }
    }
    val pickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { setHero(it) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) setHero(pendingCameraUri) }

    val canSave = draft.title.trim().isNotEmpty() &&
        items.all { it.brand.trim().isNotEmpty() && it.name.trim().isNotEmpty() }
    val hasHero = heroImage != null || (!heroRemoved && !draft.hero_image_url.isNullOrEmpty())

    fun save() {
        if (!canSave || isSaving) return
        val userId = AuthRepository.currentUserId() ?: run { error = "Sign in required."; return }
        isSaving = true; error = null
        scope.launch {
            runCatching {
                var working = draft.copy(
                    title = draft.title.trim(),
                    description = draft.description?.trim()?.takeIf { it.isNotEmpty() },
                    hero_image_url = if (heroRemoved) null else draft.hero_image_url,
                )
                val orderedItems = items.mapIndexed { i, it -> it.copy(sort_order = i) }
                DiscoverRepository.upsertFlight(working, userId)
                DiscoverRepository.replaceFlightItems(orderedItems, working.id)
                heroImage?.let { hero ->
                    val url = PhotoRepository.uploadFlightPhoto(hero, working.id, null)
                    working = working.copy(hero_image_url = url)
                    DiscoverRepository.upsertFlight(working, userId)
                }
            }.onSuccess { isSaving = false; onSaved() }
                .onFailure { isSaving = false; error = "Save failed. Please try again." }
        }
    }

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg).imePadding()) {
        GreenTopBar(if (draft.title.isEmpty()) "New Flight" else "Edit Flight", onBack = onClose, trailing = {
            if (isSaving) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            else Text("Save", color = if (canSave) Color.White else Color.White.copy(alpha = 0.5f), fontWeight = FontWeight.Bold, fontSize = 16.sp,
                modifier = Modifier.then(if (canSave) Modifier.noRippleClickable { save() } else Modifier))
        })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionLabel("Flight")
            TemperTextField("Title", draft.title, { draft = draft.copy(title = it.take(200)) })
            TemperTextField("Short description", draft.description.orEmpty(), { draft = draft.copy(description = it.takeIf { s -> s.isNotEmpty() }) }, singleLine = false, minLines = 2)

            // Hero photo
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Temper.colors.pageBg)
                    .border(1.dp, Temper.colors.border, RoundedCornerShape(10.dp)).noRippleClickable { showChooser = true }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.Image, null, tint = Temper.colors.earth, modifier = Modifier.size(18.dp))
                Text(if (hasHero) "Hero photo on file" else "Add hero photo (optional)", fontSize = 14.sp, color = Temper.colors.earth, modifier = Modifier.weight(1f))
            }
            when {
                heroImage != null -> Image(bitmap = heroImage!!.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(10.dp)))
                hasHero -> AsyncImage(model = draft.hero_image_url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(10.dp)))
            }
            if (hasHero) {
                Text("Remove hero photo", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Temper.colors.orange,
                    modifier = Modifier.noRippleClickable { heroImage = null; heroRemoved = true })
            }

            // Publish + sort
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Published", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown, modifier = Modifier.weight(1f))
                Switch(checked = draft.is_published, onCheckedChange = { draft = draft.copy(is_published = it) }, colors = SwitchDefaults.colors(checkedTrackColor = Temper.colors.green))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Sort order", fontSize = 14.sp, color = Temper.colors.earth, modifier = Modifier.weight(1f))
                Box(Modifier.size(80.dp, 44.dp).clip(RoundedCornerShape(10.dp)).background(Temper.colors.card).border(1.dp, Temper.colors.border, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                    TemperTextField("0", draft.sort_order.toString(), { draft = draft.copy(sort_order = it.filter(Char::isDigit).take(3).toIntOrNull() ?: 0) }, keyboardType = KeyboardType.Number)
                }
            }

            // Bundle
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Bundle purchase (optional)")
                Text("Fill in to show a \"Shop the flight\" button on the card.", fontSize = 12.sp, color = Temper.colors.earth)
                TemperTextField("Price label (e.g. \$64)", draft.price_label.orEmpty(), { draft = draft.copy(price_label = it.takeIf { s -> s.isNotEmpty() }) })
                TemperTextField("Savings label (e.g. save \$12)", draft.savings_label.orEmpty(), { draft = draft.copy(savings_label = it.takeIf { s -> s.isNotEmpty() }) })
                TemperTextField("Bundle URL (https://…)", draft.bundle_url.orEmpty(), { draft = draft.copy(bundle_url = it.takeIf { s -> s.isNotEmpty() }) }, keyboardType = KeyboardType.Uri, capitalization = KeyboardCapitalization.None)
                TemperTextField("Bundle discount code (optional)", draft.bundle_discount_code.orEmpty(), { draft = draft.copy(bundle_discount_code = it.takeIf { s -> s.isNotEmpty() }) }, capitalization = KeyboardCapitalization.Characters)
            }

            // Items
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Bars in this flight")
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.noRippleClickable { items = items + TastingFlightItem.newDraft(draft.id, items.size) }) {
                    Icon(Icons.Filled.Add, null, tint = Temper.colors.green, modifier = Modifier.size(15.dp))
                    Text("Add", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green)
                }
            }
            items.forEachIndexed { idx, item ->
                FlightItemRow(
                    item = item,
                    onChange = { updated -> items = items.toMutableList().also { it[idx] = updated } },
                    onDelete = if (items.size > 1) ({ items = items.filterIndexed { i, _ -> i != idx } }) else null,
                )
            }

            error?.let { Text(it, fontSize = 13.sp, color = Temper.colors.orange) }
        }
    }

    if (showChooser) {
        PhotoSourceChooser(
            onTakePhoto = { showChooser = false; val u = createCameraImageUri(context); pendingCameraUri = u; cameraLauncher.launch(u) },
            onChooseLibrary = { showChooser = false; pickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onDismiss = { showChooser = false },
        )
    }
}

@Composable
private fun FlightItemRow(item: TastingFlightItem, onChange: (TastingFlightItem) -> Unit, onDelete: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Temper.colors.card).border(1.dp, Temper.colors.border, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (onDelete != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Icon(Icons.Filled.Close, "Remove bar", tint = Temper.colors.earth.copy(alpha = 0.5f), modifier = Modifier.size(18.dp).noRippleClickable(onDelete))
            }
        }
        TemperTextField("Brand (required)", item.brand, { onChange(item.copy(brand = it.take(200))) })
        TemperTextField("Name (required)", item.name, { onChange(item.copy(name = it.take(200))) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { TemperTextField("Cacao %", item.cacao?.takeIf { it > 0 }?.toString() ?: "", { onChange(item.copy(cacao = it.filter(Char::isDigit).take(3).toIntOrNull())) }, keyboardType = KeyboardType.Number) }
            Box(Modifier.weight(1f)) { TemperTextField("Origin", item.origin.orEmpty(), { onChange(item.copy(origin = it.takeIf { s -> s.isNotEmpty() })) }) }
        }
        TemperTextField("Notes (optional)", item.description.orEmpty(), { onChange(item.copy(description = it.takeIf { s -> s.isNotEmpty() })) })
        TemperTextField("Affiliate link (https://…)", item.affiliate_url.orEmpty(), { onChange(item.copy(affiliate_url = it.takeIf { s -> s.isNotEmpty() })) }, keyboardType = KeyboardType.Uri, capitalization = KeyboardCapitalization.None)
        TemperTextField("Discount code (optional)", item.discount_code.orEmpty(), { onChange(item.copy(discount_code = it.takeIf { s -> s.isNotEmpty() })) }, capitalization = KeyboardCapitalization.Characters)
    }
}

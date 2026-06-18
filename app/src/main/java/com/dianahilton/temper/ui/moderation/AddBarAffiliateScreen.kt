package com.dianahilton.temper.ui.moderation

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
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.model.AffiliateOffer
import com.dianahilton.temper.data.model.DBBarAffiliate
import com.dianahilton.temper.data.model.StandardizedBar
import com.dianahilton.temper.data.repo.AffiliateRepository
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.TemperTextField
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.cardStyle
import com.dianahilton.temper.ui.theme.noRippleClickable
import kotlinx.coroutines.launch

/**
 * Moderator form to attach an affiliate purchase link to a bar, ported from iOS
 * `AddBarAffiliateSheet` (the moderator-dashboard flow: new + edit). Stores bar-level
 * facts + the link; on a new entry it pre-checks for an existing link for the same bar
 * identity and asks to replace. [editing] non-null edits that catalog row.
 */
@Composable
fun AddBarAffiliateScreen(
    editing: DBBarAffiliate?,
    onClose: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    prefill: StandardizedBar? = null,
) {
    val scope = rememberCoroutineScope()
    var brand by remember { mutableStateOf(editing?.brand ?: prefill?.brand ?: "") }
    var name by remember { mutableStateOf(editing?.name ?: prefill?.name ?: "") }
    var cacao by remember { mutableStateOf((editing?.cacao ?: prefill?.cacao)?.takeIf { it > 0 }?.toString() ?: "") }
    var origin by remember { mutableStateOf(editing?.origin ?: prefill?.origin ?: "") }
    var inclusions by remember { mutableStateOf(editing?.inclusions ?: "") }
    var makerOrigin by remember { mutableStateOf(editing?.maker_origin ?: "") }
    var affiliateURL by remember { mutableStateOf(editing?.affiliate_url ?: "") }
    var discountCode by remember { mutableStateOf(editing?.discount_code ?: "") }

    var isSaving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var conflict by remember { mutableStateOf<DBBarAffiliate?>(null) }
    var showReplace by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    val cacaoInt = cacao.toIntOrNull() ?: 0
    val canSave = brand.trim().isNotEmpty() && name.trim().isNotEmpty() && cacaoInt > 0 &&
        AffiliateOffer.resolveURL(affiliateURL) != null

    fun nilIfEmpty(s: String): String? = s.trim().takeIf { it.isNotEmpty() }

    fun persist(replaceTarget: DBBarAffiliate?) {
        val url = AffiliateOffer.resolveURL(affiliateURL) ?: run { error = "Enter a valid http(s) link."; return }
        val modId = AuthRepository.currentUserId() ?: run { error = "Sign in required."; return }
        isSaving = true; error = null
        scope.launch {
            val target = editing ?: replaceTarget
            runCatching {
                if (target != null) AffiliateRepository.updateBarAffiliate(
                    id = target.id, brand = brand.trim(), name = name.trim(), cacao = cacaoInt,
                    origin = nilIfEmpty(origin), region = editing?.region, chocolateType = editing?.chocolate_type,
                    inclusions = nilIfEmpty(inclusions), makerOrigin = nilIfEmpty(makerOrigin),
                    affiliateURL = url, discountCode = nilIfEmpty(discountCode),
                    sourceBarId = target.source_bar_id, moderatorId = modId,
                ) else AffiliateRepository.insertBarAffiliate(
                    brand = brand.trim(), name = name.trim(), cacao = cacaoInt,
                    origin = nilIfEmpty(origin), region = null, chocolateType = null,
                    inclusions = nilIfEmpty(inclusions), makerOrigin = nilIfEmpty(makerOrigin),
                    affiliateURL = url, discountCode = nilIfEmpty(discountCode),
                    sourceBarId = null, moderatorId = modId,
                )
            }.onSuccess { isSaving = false; onSaved() }
                .onFailure { isSaving = false; error = friendlyAffiliateError(it) }
        }
    }

    fun attemptSave() {
        if (!canSave || isSaving) return
        if (editing != null) { persist(null); return }
        // New entry: pre-check for an existing link on this identity before inserting.
        isSaving = true; error = null
        scope.launch {
            val existing = runCatching { AffiliateRepository.fetchBarAffiliateFor(brand.trim(), name.trim(), cacaoInt) }.getOrNull()
            isSaving = false
            if (existing != null) { conflict = existing; showReplace = true } else persist(null)
        }
    }

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg).imePadding()) {
        GreenTopBar(if (editing != null) "Edit purchase link" else "Add purchase link", onBack = onClose)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (conflict != null && editing == null) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Temper.colors.orange.copy(alpha = 0.08f))
                        .border(1.dp, Temper.colors.orange.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.WarningAmber, null, tint = Temper.colors.orange, modifier = Modifier.size(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Affiliate link already set", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
                        Text("Saving will replace the existing link for this bar.", fontSize = 12.sp, color = Temper.colors.earth)
                    }
                }
            }

            Section("BAR") {
                TemperTextField("Brand", brand, { brand = it.take(200) })
                TemperTextField("Name", name, { name = it.take(200) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { TemperTextField("Cacao %", cacao, { s -> cacao = s.filter(Char::isDigit).take(3) }, keyboardType = KeyboardType.Number) }
                    Box(Modifier.weight(1f)) { TemperTextField("Origin", origin, { origin = it.take(100) }) }
                }
                TemperTextField("Inclusions (optional)", inclusions, { inclusions = it.take(200) })
                TemperTextField("Maker origin (optional)", makerOrigin, { makerOrigin = it.take(100) })
            }
            Section("AFFILIATE LINK") {
                TemperTextField("https://store.example.com/bar", affiliateURL, { affiliateURL = it }, keyboardType = KeyboardType.Uri, capitalization = KeyboardCapitalization.None)
                TemperTextField("Discount code (optional)", discountCode, { discountCode = it }, capitalization = KeyboardCapitalization.Characters)
            }

            error?.let { Text(it, fontSize = 13.sp, color = Temper.colors.orange) }

            // Save
            Row(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (canSave) Temper.colors.orange else Temper.colors.orange.copy(alpha = 0.35f))
                    .then(if (canSave && !isSaving) Modifier.noRippleClickable { attemptSave() } else Modifier),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isSaving) { CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp)); Spacer(Modifier.size(8.dp)) }
                Text(if (editing != null) "Save changes" else "Save purchase link", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            if (editing != null) {
                Text(
                    "Delete affiliate link", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.orange,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().height(44.dp).noRippleClickable { showDelete = true }.padding(top = 12.dp),
                )
            }
        }
    }

    if (showReplace) {
        AlertDialog(
            onDismissRequest = { showReplace = false },
            title = { Text("Replace existing affiliate link?") },
            text = { Text("This will overwrite the link previously set for ${brand.trim()} ${name.trim()}.") },
            confirmButton = { TextButton(onClick = { showReplace = false; persist(conflict) }) { Text("Replace", color = Temper.colors.danger) } },
            dismissButton = { TextButton(onClick = { showReplace = false }) { Text("Cancel") } },
        )
    }
    if (showDelete && editing != null) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete affiliate link?") },
            text = { Text("This bar will no longer show a Shop button on Discover.") },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false; isSaving = true
                    scope.launch {
                        runCatching { AffiliateRepository.deleteBarAffiliate(editing.id) }
                            .onSuccess { isSaving = false; onSaved() }
                            .onFailure { isSaving = false; error = "Delete failed. Please try again." }
                    }
                }) { Text("Delete", color = Temper.colors.danger) }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Temper.colors.green)
        content()
    }
}

private fun friendlyAffiliateError(e: Throwable): String {
    val msg = e.message?.lowercase().orEmpty()
    return when {
        "duplicate key" in msg || "23505" in msg -> "Another moderator just added this bar. Close and reopen to edit the new entry."
        "insufficient_privilege" in msg || "42501" in msg || "permission denied" in msg || "row-level security" in msg ->
            "You don't have permission to save this. Confirm you're still signed in as a moderator."
        else -> "Save failed. Please try again."
    }
}

package com.dianahilton.temper.ui.bulk

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.repo.BarIdentificationRepository
import com.dianahilton.temper.data.util.isCancellation
import com.dianahilton.temper.data.util.uriToBitmap
import com.dianahilton.temper.ui.addbar.AddBarResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

private const val MAX_BULK_PHOTOS = 10
private const val MAX_PHOTOS_PER_BAR = 5
private val ISO_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
private fun todayUtcMillis(): Long = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** One editable bar in the bulk batch, ported from iOS `BulkEntry`. */
data class BulkEntry(
    val id: String = UUID.randomUUID().toString(),
    val image: Bitmap? = null,
    val additionalPhotos: List<Bitmap> = emptyList(),
    val brand: String = "",
    val name: String = "",
    val origin: String = "",
    val region: String = "",
    val inclusions: String = "",
    val makerOrigin: String = "",
    val cacao: String = "",
    val type: ChocolateType = ChocolateType.DARK,
    val tastingNotes: Set<String> = emptySet(),
    val rating: Double = 0.0,
    val scoreLook: Double = 0.0,
    val scoreAroma: Double = 0.0,
    val scoreFlavor: Double = 0.0,
    val scoreTexture: Double = 0.0,
    val scoreFinish: Double = 0.0,
    val notes: String = "",
    val dateMillis: Long = todayUtcMillis(),
    val isPublic: Boolean = true,
) {
    val isComplete: Boolean get() = brand.trim().isNotEmpty() && name.trim().isNotEmpty()
    val photoCount: Int get() = (if (image != null) 1 else 0) + additionalPhotos.size
    fun canAddMorePhotos(): Boolean = image != null && photoCount < MAX_PHOTOS_PER_BAR

    /** Build the persist-ready result (only valid for a complete entry). */
    fun toTriedNew(): AddBarResult.TriedNew {
        val bar = ChocolateBar(
            id = UUID.randomUUID().toString(), remoteId = null,
            brand = brand.trim(), name = name.trim(), rating = rating, cacao = cacao.toIntOrNull() ?: 0,
            origin = origin.trim(), region = region.trim(),
            inclusions = inclusions.trim(), makerOrigin = makerOrigin.trim(),
            type = type, tags = tastingNotes.toList(), notes = notes.trim(),
            date = Instant.ofEpochMilli(dateMillis).atZone(ZoneOffset.UTC).toLocalDate().format(ISO_DAY),
            isPublic = isPublic, createdAt = null,
            scoreLook = scoreLook, scoreAroma = scoreAroma, scoreFlavor = scoreFlavor,
            scoreTexture = scoreTexture, scoreFinish = scoreFinish,
        )
        return AddBarResult.TriedNew(bar, image, additionalPhotos)
    }
}

data class BulkUploadUiState(
    val step: Step = Step.PICK,
    val images: List<Bitmap> = emptyList(),
    val entries: List<BulkEntry> = emptyList(),
    val isIdentifying: Boolean = false,
    val identifyError: String? = null,
    val saveError: String? = null,
) {
    enum class Step { PICK, REVIEW }
}

/** The result of preparing a Save All: the persist-ready bars + how many were skipped. */
data class BulkSaveOutcome(val results: List<AddBarResult>, val skippedCount: Int)

/**
 * Backs [BulkUploadScreen], ported from iOS `BulkUploadView`. Step 1 picks up to ten
 * photos; "Identify" runs them through the batch AI edge function (or the user skips to
 * manual entry); step 2 is an editable review list. Saving hands the valid entries back
 * to the host as [AddBarResult]s (persisted through the offline-aware [com.dianahilton.temper.data.repo.BarSaveService]).
 */
class BulkUploadViewModel : ViewModel() {
    private val _state = MutableStateFlow(BulkUploadUiState())
    val state: StateFlow<BulkUploadUiState> = _state.asStateFlow()

    /** Decode the picked photos for the pick step (replaces the current selection, capped). */
    fun onPhotosPicked(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val decoded = uris.take(MAX_BULK_PHOTOS).mapNotNull { uriToBitmap(context, it) }
            if (decoded.isNotEmpty()) _state.value = _state.value.copy(images = decoded)
        }
    }

    /** Run the whole batch through the AI identifier and move to the review step. Photos
     *  the model couldn't read become blank entries (never dropped), matching iOS. */
    fun identifyBatch() {
        val imgs = _state.value.images
        if (imgs.isEmpty()) return
        _state.value = _state.value.copy(isIdentifying = true, identifyError = null)
        viewModelScope.launch {
            runCatching { BarIdentificationRepository.identifyBars(imgs) }
                .onSuccess { results ->
                    // Claude may return out-of-range / duplicate indices: accept a claimed
                    // index only if valid, else fall back to response position; first wins.
                    val byIndex = HashMap<Int, com.dianahilton.temper.data.model.BatchBarIdentification>()
                    results.forEachIndexed { i, r ->
                        val slot = when {
                            r.index in imgs.indices -> r.index
                            i in imgs.indices -> i
                            else -> return@forEachIndexed
                        }
                        if (byIndex[slot] == null) byIndex[slot] = r
                    }
                    val entries = imgs.mapIndexed { i, img ->
                        val r = byIndex[i]
                        if (r != null) BulkEntry(
                            image = img, brand = r.brand, name = r.name, origin = r.origin,
                            inclusions = r.inclusions.orEmpty(), makerOrigin = r.makerOrigin.orEmpty(),
                            cacao = r.cacaoPercentage?.toString() ?: "",
                            type = ChocolateType.fromRaw(r.chocolateType), tastingNotes = r.tastingNotes.toSet(),
                        ) else BulkEntry(image = img)
                    }
                    _state.value = _state.value.copy(isIdentifying = false, entries = entries, step = BulkUploadUiState.Step.REVIEW)
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        isIdentifying = false,
                        identifyError = if (isCancellation(e)) null
                        else "Couldn't identify these photos. Try clearer images of the packaging, or continue without AI.",
                    )
                }
        }
    }

    /** Skip AI: turn each picked photo into a blank entry to fill in by hand. */
    fun skipToManualEntry() {
        _state.value = _state.value.copy(
            entries = _state.value.images.map { BulkEntry(image = it) },
            step = BulkUploadUiState.Step.REVIEW,
        )
    }

    /** Append more photos as blank entries (review step "Add More Bars"). */
    fun appendMore(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val decoded = uris.mapNotNull { uriToBitmap(context, it) }
            if (decoded.isNotEmpty()) {
                _state.value = _state.value.copy(entries = _state.value.entries + decoded.map { BulkEntry(image = it) })
            }
        }
    }

    fun updateEntry(entry: BulkEntry) {
        _state.value = _state.value.copy(entries = _state.value.entries.map { if (it.id == entry.id) entry else it })
    }

    fun removeEntry(id: String) {
        val remaining = _state.value.entries.filterNot { it.id == id }
        _state.value = _state.value.copy(
            entries = remaining,
            step = if (remaining.isEmpty()) BulkUploadUiState.Step.PICK else _state.value.step,
        )
    }

    fun clearIdentifyError() { _state.value = _state.value.copy(identifyError = null) }
    fun clearSaveError() { _state.value = _state.value.copy(saveError = null) }

    /**
     * Build the persist-ready results for the complete entries. Incomplete entries (no
     * brand/name) are kept on screen with an error rather than saved (iOS `saveAll`).
     */
    fun prepareSave(): BulkSaveOutcome {
        val (valid, invalid) = _state.value.entries.partition { it.isComplete }
        val results = valid.map { it.toTriedNew() }
        _state.value = if (invalid.isEmpty()) {
            _state.value.copy(saveError = null)
        } else {
            _state.value.copy(entries = invalid, saveError = "${invalid.size} bar(s) need a brand and name before saving.")
        }
        return BulkSaveOutcome(results, invalid.size)
    }
}

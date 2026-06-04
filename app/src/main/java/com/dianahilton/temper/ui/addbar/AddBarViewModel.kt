package com.dianahilton.temper.ui.addbar

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dianahilton.temper.data.model.BarIdentification
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.data.repo.BarIdentificationRepository
import com.dianahilton.temper.data.util.downloadBitmap
import com.dianahilton.temper.data.util.uriToBitmap
import com.dianahilton.temper.ui.components.allFlavorNotes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Form state + behaviour for the Add/Edit screen, ported from iOS `AddBarView`'s
 * `@State` and its prefill/duplicate/validation logic. A plain Compose state holder
 * (not an AndroidX ViewModel) created with `remember`, because the persisting save
 * runs on [com.dianahilton.temper.ui.home.HomeViewModel]'s scope so it survives this
 * screen's dismissal — here we only hold the form, decode photos, and build the
 * [AddBarResult].
 *
 * [existingBars] is a snapshot of the user's bars used for duplicate detection;
 * [scope] backs photo decoding and the 500 ms duplicate-check debounce.
 */
class AddBarViewModel(
    private val request: AddBarRequest,
    private val existingBars: List<ChocolateBar>,
    private val scope: CoroutineScope,
) {
    val editingBar: ChocolateBar? = request.editingBar
    val editingWishlist: WishlistItem? = request.editingWishlist
    val startAsTried: Boolean = request.startAsTried

    // Set when the user taps "Update Existing" on the duplicate popup — converts a
    // new entry into an edit of the matched bar (iOS `overrideEditBar`).
    var overrideEditBar by mutableStateOf<ChocolateBar?>(null)
        private set
    private val activeEditBar: ChocolateBar? get() = overrideEditBar ?: editingBar
    val isEditing: Boolean get() = editingBar != null || editingWishlist != null || overrideEditBar != null

    // ── Form fields ──────────────────────────────────────────────────────────
    var saveToTried by mutableStateOf(true)
        private set
    var brand by mutableStateOf("")
        private set
    var name by mutableStateOf("")
        private set
    var cacao by mutableStateOf("")
        private set
    var origin by mutableStateOf("")
        private set
    var region by mutableStateOf("")
        private set
    var inclusions by mutableStateOf("")
        private set
    var makerOrigin by mutableStateOf("")
        private set
    var type by mutableStateOf(ChocolateType.DARK)
        private set
    var rating by mutableStateOf(0.0)
        private set
    var dateMillis by mutableStateOf(todayUtcMillis())
        private set
    var selectedTags by mutableStateOf<Set<String>>(emptySet())
        private set
    var notes by mutableStateOf("")
        private set
    var isPublic by mutableStateOf(true)
        private set
    var scoreLook by mutableStateOf(0.0)
        private set
    var scoreAroma by mutableStateOf(0.0)
        private set
    var scoreFlavor by mutableStateOf(0.0)
        private set
    var scoreTexture by mutableStateOf(0.0)
        private set
    var scoreFinish by mutableStateOf(0.0)
        private set

    // ── Photos ───────────────────────────────────────────────────────────────
    var mainImage by mutableStateOf<Bitmap?>(null)
        private set
    var mainPhotoURL by mutableStateOf<String?>(null)
        private set
    var photoRemoved by mutableStateOf(false)
        private set
    var extraImages by mutableStateOf<List<Bitmap>>(emptyList())
        private set
    var extraPhotoURLs by mutableStateOf<List<String>>(emptyList())
        private set
    var photoLoadError by mutableStateOf<String?>(null)
        private set

    // ── Wizard / alerts / duplicate ─────────────────────────────────────────
    /** 0 basics · 1 details · 2 scoring · 3 tasting-notes (iOS WizardStep). */
    var step by mutableStateOf(0)
        private set
    var showMissingInfo by mutableStateOf(false)
        private set
    var duplicateMatch by mutableStateOf<ChocolateBar?>(null)
        private set
    var duplicateDismissed by mutableStateOf(false)
        private set

    // ── AI identify (4h) ───────────────────────────────────────────────────────
    var isIdentifying by mutableStateOf(false)
        private set
    var identifyError by mutableStateOf<String?>(null)
        private set
    var identifyResult by mutableStateOf<BarIdentification?>(null)
        private set

    init { prefill() }

    /** New entries (and wishlist→tried promotion) use the multi-step wizard; edits
     *  use the single scrolling screen. Recomputed each read so tapping "Update
     *  Existing" (which sets [overrideEditBar]) flips to the single-screen body. */
    val usesWizard: Boolean
        get() = (editingWishlist != null && startAsTried) || !isEditing
    val totalWizardSteps: Int get() = if (saveToTried) 4 else 2
    private val hasMain: Boolean get() = mainImage != null || (mainPhotoURL != null && !photoRemoved)
    private val currentPhotoCount: Int
        get() = (if (hasMain) 1 else 0) + extraImages.size + extraPhotoURLs.size

    // ── Field setters (clamp to iOS limits; debounce dup-check on key fields) ──
    fun updateSaveToTried(v: Boolean) { saveToTried = v }
    fun updateBrand(s: String) { brand = s.take(200); debounceDuplicate() }
    fun updateName(s: String) { name = s.take(200); debounceDuplicate() }
    fun updateCacao(s: String) {
        val digits = s.filter(Char::isDigit)
        cacao = if ((digits.toIntOrNull() ?: 0) > 100) "100" else digits
        debounceDuplicate()
    }
    fun updateOrigin(s: String) { origin = s.take(100) }
    fun updateRegion(s: String) { region = s.take(100) }
    fun updateInclusions(s: String) { inclusions = s.take(200); debounceDuplicate() }
    fun updateMakerOrigin(s: String) { makerOrigin = s.take(100) }
    fun updateType(t: ChocolateType) { type = t }
    fun updateRating(v: Double) { rating = v }
    fun updateScoreLook(v: Double) { scoreLook = v }
    fun updateScoreAroma(v: Double) { scoreAroma = v }
    fun updateScoreFlavor(v: Double) { scoreFlavor = v }
    fun updateScoreTexture(v: Double) { scoreTexture = v }
    fun updateScoreFinish(v: Double) { scoreFinish = v }
    fun updateDateMillis(m: Long) { dateMillis = m }
    fun updateNotes(s: String) { notes = s.take(5000) }
    fun updatePublic(v: Boolean) { isPublic = v }
    fun toggleTag(tag: String) {
        selectedTags = if (tag in selectedTags) selectedTags - tag else selectedTags + tag
    }
    fun dismissMissingInfo() { showMissingInfo = false }

    // ── Photos ─────────────────────────────────────────────────────────────
    /** Decode picked gallery URIs. With no hero yet, the first becomes the hero and
     *  the rest extras; otherwise all go in as extras — capped at 5 total. */
    fun onPhotosPicked(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val decoded = uris.mapNotNull { uriToBitmap(context, it) }
            if (decoded.isEmpty()) {
                photoLoadError = PHOTO_LOAD_ERROR
                return@launch
            }
            var rest = decoded
            if (!hasMain) {
                mainImage = rest.first(); photoRemoved = false; photoLoadError = null
                rest = rest.drop(1)
            }
            val room = (MAX_PHOTOS - currentPhotoCount).coerceAtLeast(0)
            if (room > 0 && rest.isNotEmpty()) extraImages = extraImages + rest.take(room)
        }
    }

    fun canAddMorePhotos(): Boolean = hasMain && currentPhotoCount < MAX_PHOTOS
    fun photoCountLabel(): String = "$currentPhotoCount/$MAX_PHOTOS"

    /** Remove the hero; promote the first extra (stored URL or fresh bitmap) into its
     *  place so a bar never ends up with extras but no hero (iOS `removeMainPhoto`). */
    fun removeMain() {
        photoLoadError = null
        val firstURL = extraPhotoURLs.firstOrNull()
        if (firstURL != null) {
            extraPhotoURLs = extraPhotoURLs.drop(1)
            mainImage = null; mainPhotoURL = null; photoRemoved = false
            scope.launch {
                val bmp = downloadBitmap(firstURL)
                if (bmp != null) mainImage = bmp else photoLoadError = PHOTO_LOAD_ERROR
            }
            return
        }
        val firstImg = extraImages.firstOrNull()
        if (firstImg != null) {
            extraImages = extraImages.drop(1)
            mainImage = firstImg; mainPhotoURL = null; photoRemoved = false
            return
        }
        mainImage = null; mainPhotoURL = null; photoRemoved = true
    }

    fun removeExtraImage(bmp: Bitmap) { extraImages = extraImages.filterNot { it === bmp } }
    fun removeExtraURL(url: String) { extraPhotoURLs = extraPhotoURLs.filterNot { it == url } }

    // ── AI identify ────────────────────────────────────────────────────────────
    /** Identify is offered for a freshly-picked hero bitmap; the edge function
     *  enforces Pro/AI entitlement server-side (iOS `runIdentify`). */
    val canIdentify: Boolean get() = mainImage != null

    fun runIdentify() {
        val img = mainImage ?: return
        if (isIdentifying) return
        isIdentifying = true
        identifyError = null
        scope.launch {
            runCatching { BarIdentificationRepository.identifyBar(img) }
                .onSuccess { result ->
                    isIdentifying = false
                    if (result.brand.isBlank() && result.name.isBlank()) {
                        identifyError = "Couldn't identify a chocolate bar in this photo. Try a clearer image of the packaging."
                    } else {
                        identifyResult = result
                    }
                }
                .onFailure {
                    isIdentifying = false
                    identifyError = "Couldn't identify this photo. Please try a different image, or check your connection."
                }
        }
    }

    fun dismissIdentifyError() { identifyError = null }
    fun dismissIdentifyResult() { identifyResult = null }

    /** Apply the (reviewed) AI fields onto the form, only overwriting non-empty
     *  values and intersecting tasting notes with the known wheel tokens. */
    fun applyIdentification(r: BarIdentification) {
        if (r.brand.isNotEmpty()) brand = r.brand.take(200)
        if (r.name.isNotEmpty()) name = r.name.take(200)
        if (r.origin.isNotEmpty()) origin = r.origin.take(100)
        r.cacaoPercentage?.let { cacao = it.coerceIn(0, 100).toString() }
        r.chocolateType?.let { type = ChocolateType.fromRaw(it) }
        selectedTags = selectedTags + r.tastingNotes.filter { it in allFlavorNotes }
        if (r.inclusions.isNotEmpty()) inclusions = r.inclusions.take(200)
        if (r.makerOrigin.isNotEmpty()) makerOrigin = r.makerOrigin.take(100)
        identifyResult = null
    }

    // ── Wizard navigation ─────────────────────────────────────────────────────
    fun goTo(s: Int) { step = s }
    fun goBack() { if (step > 0) step -= 1 }

    /** Footer primary tap. Returns a built [AddBarResult] when this step saves,
     *  else null (it only advanced the wizard or flagged a validation error). */
    fun primaryAction(): AddBarResult? = when (step) {
        0 -> { if (validateBasics()) { goTo(1) } else { showMissingInfo = true }; null }
        1 -> if (saveToTried) { goTo(2); null } else build()
        2 -> { goTo(3); null }
        else -> build()
    }

    fun validateBasics(): Boolean = brand.trim().isNotEmpty() && name.trim().isNotEmpty()

    // ── Duplicate detection ───────────────────────────────────────────────────
    private var dupJob: Job? = null
    private fun debounceDuplicate() {
        if (isEditing) return
        dupJob?.cancel()
        dupJob = scope.launch {
            delay(500)
            checkDuplicate()
        }
    }
    private fun checkDuplicate() {
        val b = brand.trim().lowercase(); val n = name.trim().lowercase()
        if (b.isEmpty() || n.isEmpty()) { duplicateMatch = null; return }
        val cacaoVal = cacao.toIntOrNull() ?: 0
        val inc = inclusions.trim().lowercase()
        duplicateMatch = existingBars.firstOrNull { bar ->
            bar.id != editingBar?.id &&
                bar.brand.lowercase() == b && bar.name.lowercase() == n &&
                bar.cacao == cacaoVal && bar.inclusions.trim().lowercase() == inc
        }
        if (duplicateMatch != null) duplicateDismissed = false
    }
    fun dismissDuplicate() { duplicateDismissed = true }

    /** "Update Existing": edit the matched bar instead of logging a new tasting. */
    fun updateExisting() {
        val match = duplicateMatch ?: return
        overrideEditBar = match
        prefillFromBar(match)
        duplicateMatch = null
        duplicateDismissed = true
        // usesWizard is now false (isEditing), so the body swaps to the single screen.
    }

    val showDuplicatePopup: Boolean get() = duplicateMatch != null && !duplicateDismissed && !isEditing

    // ── Prefill ────────────────────────────────────────────────────────────────
    private fun prefill() {
        val eb = editingBar
        val ew = editingWishlist
        when {
            eb != null -> prefillFromBar(eb)
            ew != null -> {
                saveToTried = startAsTried
                brand = ew.brand; name = ew.name
                cacao = if (ew.cacao > 0) ew.cacao.toString() else ""
                origin = ew.origin; region = ew.region; inclusions = ew.inclusions; makerOrigin = ew.makerOrigin
                type = ew.type
                selectedTags = ew.tags.toSet(); notes = ew.notes
                mainPhotoURL = ew.photoURL
                if (startAsTried) step = 2 // jump straight to scoring on promotion
            }
            request.initialList != null -> saveToTried = request.initialList == AddBarInitialList.TRIED
        }
    }

    private fun prefillFromBar(b: ChocolateBar) {
        saveToTried = true
        brand = b.brand; name = b.name
        cacao = if (b.cacao > 0) b.cacao.toString() else ""
        origin = b.origin; region = b.region; inclusions = b.inclusions; makerOrigin = b.makerOrigin
        type = b.type; rating = b.rating; selectedTags = b.tags.toSet(); notes = b.notes; isPublic = b.isPublic
        // Scores fall back to the overall rating when a legacy bar stored no breakdown.
        val r = b.rating
        scoreLook = b.scoreLook ?: r
        scoreAroma = b.scoreAroma ?: r
        scoreFlavor = b.scoreFlavor ?: r
        scoreTexture = b.scoreTexture ?: r
        scoreFinish = b.scoreFinish ?: r
        extraPhotoURLs = b.photoURLs
        dateMillis = parseDayToMillis(b.date)
        mainPhotoURL = b.photoURL
    }

    // ── Build the persist-ready result ─────────────────────────────────────────
    fun build(): AddBarResult? {
        val b = brand.trim(); val n = name.trim()
        if (b.isEmpty() || n.isEmpty()) { showMissingInfo = true; return null }
        val dateStr = dayString()
        val cacaoInt = cacao.toIntOrNull() ?: 0
        val tagsList = selectedTags.toList()
        val mainBmp = mainImage

        if (saveToTried) {
            val eb = activeEditBar
            // New hero will be uploaded → null now; kept existing URL preserved;
            // explicit removal → null (iOS keptPhotoURL).
            val photoURL = when {
                photoRemoved -> null
                mainImage != null -> null
                else -> mainPhotoURL
            }
            val bar = ChocolateBar(
                id = eb?.id ?: editingWishlist?.id ?: UUID.randomUUID().toString(),
                remoteId = eb?.remoteId,
                brand = b, name = n, rating = rating, cacao = cacaoInt,
                origin = origin.trim(), region = region.trim(),
                inclusions = inclusions.trim(), makerOrigin = makerOrigin.trim(),
                type = type, tags = tagsList, notes = notes.trim(),
                date = dateStr, photoURL = photoURL, photoURLs = extraPhotoURLs,
                isPublic = isPublic,
                createdAt = eb?.createdAt ?: nowIso(),
                scoreLook = scoreLook, scoreAroma = scoreAroma, scoreFlavor = scoreFlavor,
                scoreTexture = scoreTexture, scoreFinish = scoreFinish,
            )
            return when {
                editingWishlist != null -> AddBarResult.Promote(bar, mainBmp, extraImages, editingWishlist)
                eb != null -> AddBarResult.TriedEdit(bar, eb, mainBmp, extraImages)
                else -> AddBarResult.TriedNew(bar, mainBmp, extraImages)
            }
        } else {
            val photoURL = when {
                photoRemoved -> null
                mainImage != null -> null
                else -> mainPhotoURL ?: editingWishlist?.photoURL
            }
            val item = WishlistItem(
                id = editingWishlist?.id ?: UUID.randomUUID().toString(),
                remoteId = editingWishlist?.remoteId,
                brand = b, name = n, cacao = cacaoInt,
                origin = origin.trim(), region = region.trim(),
                inclusions = inclusions.trim(), makerOrigin = makerOrigin.trim(),
                type = type, tags = tagsList, notes = notes.trim(),
                photoURL = photoURL, createdAt = editingWishlist?.createdAt,
            )
            return if (editingWishlist != null) AddBarResult.WishlistEdit(item, editingWishlist, mainBmp)
            else AddBarResult.WishlistNew(item, mainBmp)
        }
    }

    // ── Date helpers (picker millis are UTC midnight; store the picked day) ─────
    fun dayString(): String =
        Instant.ofEpochMilli(dateMillis).atZone(ZoneOffset.UTC).toLocalDate().format(ISO_DAY)

    val dateDisplay: String
        get() {
            val d = Instant.ofEpochMilli(dateMillis).atZone(ZoneOffset.UTC).toLocalDate()
            return if (d == LocalDate.now()) "Today" else d.format(MEDIUM_DAY)
        }

    private fun parseDayToMillis(date: String): Long {
        val d = runCatching { LocalDate.parse(date) }.getOrNull()
            ?: runCatching { YearMonth.parse(date).atDay(1) }.getOrNull()
            ?: LocalDate.now()
        return d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    private companion object {
        const val MAX_PHOTOS = 5
        const val PHOTO_LOAD_ERROR =
            "Couldn't load this photo. If you use cloud photos, make sure it's downloaded to this device, then try again."
        val ISO_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val MEDIUM_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
        fun todayUtcMillis(): Long =
            LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        fun nowIso(): String = OffsetDateTime.now(ZoneId.of("UTC")).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
    }
}

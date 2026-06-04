package com.dianahilton.temper.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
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
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.absorbPointerInput
import com.dianahilton.temper.ui.theme.cardStyle
import com.dianahilton.temper.ui.theme.noRippleClickable
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Which list the filter sheet is configuring (drives which sections show). */
enum class FilterContext { TRIED, WISHLIST, COMMUNITY }

enum class SortOption(val label: String) {
    RATING("Highest Rated"),
    RECENTLY_ADDED("Recently Added"),
    NAME("Name"),
}

/**
 * Mutable filter selections, ported from iOS `FilterState`. A plain Compose state
 * holder created with `remember` in each list screen; the [FilterSheet] mutates it
 * and the list reads it. Date-tried range is deferred (the fiddliest piece); every
 * other axis from iOS is here.
 */
class FilterState(private val defaultSort: SortOption = SortOption.RATING) {
    var selectedTypes by mutableStateOf<Set<ChocolateType>>(emptySet())
    var selectedBrands by mutableStateOf<Set<String>>(emptySet())
    var selectedOrigins by mutableStateOf<Set<String>>(emptySet())
    var cacaoMin by mutableStateOf(0)
    var cacaoMax by mutableStateOf(100)
    var ratingMin by mutableStateOf(0.0)
    var ratingMax by mutableStateOf(10.0)
    var dateTriedFrom by mutableStateOf("") // "yyyy-MM" inclusive lower bound, "" = any
    var dateTriedTo by mutableStateOf("")   // "yyyy-MM" inclusive upper bound, "" = any
    var sortOption by mutableStateOf(defaultSort)

    /** Active = the list is being narrowed (sort is excluded so the funnel doesn't
     *  light up just because of the default ordering). */
    val isActive: Boolean
        get() = selectedTypes.isNotEmpty() || selectedBrands.isNotEmpty() || selectedOrigins.isNotEmpty() ||
            cacaoMin > 0 || cacaoMax < 100 || ratingMin > 0.0 || ratingMax < 10.0 ||
            dateTriedFrom.isNotEmpty() || dateTriedTo.isNotEmpty()

    fun reset() {
        selectedTypes = emptySet(); selectedBrands = emptySet(); selectedOrigins = emptySet()
        cacaoMin = 0; cacaoMax = 100
        ratingMin = 0.0; ratingMax = 10.0
        dateTriedFrom = ""; dateTriedTo = ""
        sortOption = defaultSort
    }

    fun toggleType(t: ChocolateType) {
        selectedTypes = if (t in selectedTypes) selectedTypes - t else selectedTypes + t
    }
    fun toggleBrand(b: String) {
        selectedBrands = if (b in selectedBrands) selectedBrands - b else selectedBrands + b
    }
    fun toggleOrigin(o: String) {
        selectedOrigins = if (o in selectedOrigins) selectedOrigins - o else selectedOrigins + o
    }
}

/** The funnel button shown next to a search bar (iOS `FilterButton`). */
@Composable
fun FilterButton(isActive: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Icon(
        Icons.Filled.FilterList,
        contentDescription = "Filters",
        tint = if (isActive) Temper.colors.orange else Temper.colors.green,
        modifier = modifier.size(24.dp).noRippleClickable(onClick),
    )
}

/**
 * Full-screen filter sheet, ported from iOS `FilterSheet`. Reset/Apply header, then
 * context-aware sections: Sort (not community), Type, Cacao %, Rating (not wishlist),
 * Brand, Origin. Brand/Origin are toggle-chip multi-selects.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(
    state: FilterState,
    context: FilterContext,
    availableBrands: List<String>,
    availableOrigins: List<String>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Closes only the sheet (back arrow / Apply / system back all land here),
    // never the list behind it.
    BackHandler(enabled = true) { onDismiss() }
    Column(modifier.fillMaxSize().background(Temper.colors.pageBg).absorbPointerInput()) {
        GreenTopBar("Filters", onDismiss)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // Reset / Apply
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Reset", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green, modifier = Modifier.noRippleClickable { state.reset() })
                Spacer(Modifier.weight(1f))
                Text(
                    "Apply",
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Temper.colors.green)
                        .noRippleClickable(onDismiss)
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }

            if (context != FilterContext.COMMUNITY) {
                val options = if (context == FilterContext.WISHLIST) {
                    listOf(SortOption.RECENTLY_ADDED, SortOption.NAME)
                } else {
                    SortOption.entries
                }
                FilterSection("Sort By") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        options.forEach { opt ->
                            SelectableChip(opt.label, state.sortOption == opt, Modifier.weight(1f)) { state.sortOption = opt }
                        }
                    }
                }
            }

            FilterSection("Type") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChocolateType.entries.forEach { type ->
                        SelectableChip(type.raw, type in state.selectedTypes, Modifier.weight(1f)) { state.toggleType(type) }
                    }
                }
            }

            FilterSection("Cacao %") {
                RangeRow(
                    lo = state.cacaoMin.toFloat(), hi = state.cacaoMax.toFloat(), range = 0f..100f, stepTo = 5f,
                    label = { "${it.roundToInt()}%" },
                    onChange = { a, b -> state.cacaoMin = a.roundToInt(); state.cacaoMax = b.roundToInt() },
                )
            }

            if (context != FilterContext.WISHLIST) {
                FilterSection("Rating") {
                    RangeRow(
                        lo = state.ratingMin.toFloat(), hi = state.ratingMax.toFloat(), range = 0f..10f, stepTo = 0.5f,
                        label = { String.format(Locale.US, "%.1f", it) },
                        onChange = { a, b -> state.ratingMin = a.toDouble(); state.ratingMax = b.toDouble() },
                    )
                }
            }

            if (context != FilterContext.WISHLIST) {
                FilterSection("Date Tried") {
                    DateRangeRow(
                        from = state.dateTriedFrom,
                        to = state.dateTriedTo,
                        onFrom = { state.dateTriedFrom = it },
                        onTo = { state.dateTriedTo = it },
                    )
                }
            }

            if (availableBrands.isNotEmpty()) {
                FilterSection("Brand") {
                    ChipFlow(availableBrands, state.selectedBrands) { state.toggleBrand(it) }
                }
            }
            if (availableOrigins.isNotEmpty()) {
                FilterSection("Origin") {
                    ChipFlow(availableOrigins, state.selectedOrigins) { state.toggleOrigin(it) }
                }
            }
            Spacer(Modifier.size(40.dp))
        }
    }
}

@Composable
private fun FilterSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(title)
        content()
    }
}

@Composable
private fun SelectableChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        color = if (selected) Color.White else Temper.colors.brown,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Temper.colors.green else Temper.colors.card)
            .border(1.dp, if (selected) Temper.colors.green else Temper.colors.border, RoundedCornerShape(10.dp))
            .noRippleClickable(onClick)
            .padding(vertical = 10.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipFlow(items: List<String>, selected: Set<String>, onToggle: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            val on = item in selected
            Text(
                item,
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = if (on) Color.White else Temper.colors.brown,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) Temper.colors.green else Temper.colors.card)
                    .border(1.dp, if (on) Temper.colors.green else Temper.colors.border, RoundedCornerShape(8.dp))
                    .noRippleClickable { onToggle(item) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun RangeRow(
    lo: Float,
    hi: Float,
    range: ClosedFloatingPointRange<Float>,
    stepTo: Float,
    label: (Float) -> String,
    onChange: (Float, Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row {
            Text(label(lo), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Temper.colors.green)
            Spacer(Modifier.weight(1f))
            Text(label(hi), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Temper.colors.green)
        }
        RangeSlider(
            value = lo..hi,
            onValueChange = { r ->
                val a = (r.start / stepTo).roundToInt() * stepTo
                val b = (r.endInclusive / stepTo).roundToInt() * stepTo
                onChange(a, b)
            },
            // Keep the system back-swipe from hijacking a thumb drag that starts
            // near the screen edge (the lo thumb at 0%).
            modifier = Modifier.fillMaxWidth().systemGestureExclusion(),
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Temper.colors.green,
                activeTrackColor = Temper.colors.green,
            ),
        )
    }
}

@Composable
private fun DateRangeRow(from: String, to: String, onFrom: (String) -> Unit, onTo: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DateField("From", from, Modifier.weight(1f), onFrom)
        DateField("To", to, Modifier.weight(1f), onTo)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth)
        Row(
            Modifier.fillMaxWidth().cardStyle(padding = 12.dp).noRippleClickable { show = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(monthLabel(value), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (value.isEmpty()) Temper.colors.earth else Temper.colors.brown)
            Spacer(Modifier.weight(1f))
            if (value.isEmpty()) {
                Icon(Icons.Filled.CalendarToday, null, tint = Temper.colors.green, modifier = Modifier.size(16.dp))
            } else {
                Icon(Icons.Filled.Close, "Clear", tint = Temper.colors.earth, modifier = Modifier.size(16.dp).noRippleClickable { onChange("") })
            }
        }
    }
    if (show) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = monthToMillis(value))
        DatePickerDialog(
            onDismissRequest = { show = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { onChange(millisToMonth(it)) }
                    show = false
                }) { Text("Done") }
            },
            dismissButton = { TextButton(onClick = { show = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = pickerState, showModeToggle = false)
        }
    }
}

/** "yyyy-MM" → "MMM yyyy" (e.g. "May 2026"); blank → "Any". */
private fun monthLabel(yearMonth: String): String {
    if (yearMonth.isEmpty()) return "Any"
    return runCatching { YearMonth.parse(yearMonth).format(MONTH_LABEL_FMT) }.getOrDefault(yearMonth)
}

private val MONTH_LABEL_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)
private val MONTH_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM")

private fun monthToMillis(yearMonth: String): Long? =
    runCatching { YearMonth.parse(yearMonth).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()

private fun millisToMonth(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().format(MONTH_FMT)

// ── Apply helpers ────────────────────────────────────────────────────────────

/** Coerce a bar's stored `date` into a "yyyy-MM" for range comparison (iOS
 *  `FullListView.yearMonthPrefix`): new bars are "yyyy-MM-dd" (first 7 chars),
 *  legacy "yyyy-MM" kept as-is, a bare "yyyy" padded so the compare still works. */
private fun yearMonthPrefix(date: String): String = when {
    date.length >= 7 -> date.substring(0, 7)
    date.length == 4 && date.toIntOrNull() != null -> "$date-01"
    else -> date
}

/** Filter + sort the user's tasted bars (iOS `FullListView.filtered`). */
fun applyBarFilters(bars: List<ChocolateBar>, search: String, state: FilterState): List<ChocolateBar> {
    var r = bars
    val q = search.trim().lowercase()
    if (q.isNotEmpty()) {
        r = r.filter {
            it.brand.lowercase().contains(q) || it.name.lowercase().contains(q) ||
                it.origin.lowercase().contains(q) || it.region.lowercase().contains(q) ||
                it.tags.any { t -> t.lowercase().contains(q) }
        }
    }
    if (state.selectedTypes.isNotEmpty()) r = r.filter { it.type in state.selectedTypes }
    if (state.selectedBrands.isNotEmpty()) r = r.filter { it.brand in state.selectedBrands }
    if (state.selectedOrigins.isNotEmpty()) r = r.filter { it.origin in state.selectedOrigins }
    if (state.cacaoMin > 0 || state.cacaoMax < 100) r = r.filter { it.cacao in state.cacaoMin..state.cacaoMax }
    if (state.ratingMin > 0.0 || state.ratingMax < 10.0) r = r.filter { it.rating >= state.ratingMin && it.rating <= state.ratingMax }
    if (state.dateTriedFrom.isNotEmpty()) r = r.filter { yearMonthPrefix(it.date) >= state.dateTriedFrom }
    if (state.dateTriedTo.isNotEmpty()) r = r.filter { yearMonthPrefix(it.date) <= state.dateTriedTo }
    return when (state.sortOption) {
        SortOption.RATING -> r.sortedWith(compareByDescending<ChocolateBar> { it.rating }.thenBy { it.name.lowercase() })
        SortOption.RECENTLY_ADDED -> r.sortedByDescending { it.createdAt ?: "" }
        SortOption.NAME -> r.sortedBy { it.name.lowercase() }
    }
}

/** Filter + sort wishlist items (iOS `WishlistView.filtered`). */
fun applyWishlistFilters(items: List<WishlistItem>, search: String, state: FilterState): List<WishlistItem> {
    var r = items
    val q = search.trim().lowercase()
    if (q.isNotEmpty()) r = r.filter { it.brand.lowercase().contains(q) || it.name.lowercase().contains(q) }
    if (state.selectedTypes.isNotEmpty()) r = r.filter { it.type in state.selectedTypes }
    if (state.selectedBrands.isNotEmpty()) r = r.filter { it.brand in state.selectedBrands }
    if (state.selectedOrigins.isNotEmpty()) r = r.filter { it.origin in state.selectedOrigins }
    if (state.cacaoMin > 0 || state.cacaoMax < 100) r = r.filter { it.cacao in state.cacaoMin..state.cacaoMax }
    return when (state.sortOption) {
        SortOption.NAME -> r.sortedBy { it.name.lowercase() }
        else -> r.sortedByDescending { it.createdAt ?: "" }
    }
}

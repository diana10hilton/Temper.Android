package com.dianahilton.temper.ui.wishlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.ui.components.BarCardView
import com.dianahilton.temper.ui.components.FilterButton
import com.dianahilton.temper.ui.components.FilterContext
import com.dianahilton.temper.ui.components.FilterSheet
import com.dianahilton.temper.ui.components.FilterState
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.SortOption
import com.dianahilton.temper.ui.components.TemperTextField
import com.dianahilton.temper.ui.components.applyBarFilters
import com.dianahilton.temper.ui.theme.Temper

/**
 * The full "Tried" list, ported from iOS `FullListView`. Searchable + filterable
 * list of [BarCardView]s over the user's bars (supplied by the host's already-loaded
 * HomeViewModel); tapping one opens the bar detail. Edit / delete live in the detail.
 */
@Composable
fun FullListScreen(
    bars: List<ChocolateBar>,
    onBack: () -> Unit,
    onOpenBar: (ChocolateBar) -> Unit,
    modifier: Modifier = Modifier,
) {
    var search by remember { mutableStateOf("") }
    val filterState = remember { FilterState(SortOption.RATING) }
    var showFilters by remember { mutableStateOf(false) }
    val availableBrands = remember(bars) { bars.map { it.brand }.filter { it.isNotEmpty() }.distinct().sorted() }
    val availableOrigins = remember(bars) { bars.map { it.origin }.filter { it.isNotEmpty() }.distinct().sorted() }
    val filtered = applyBarFilters(bars, search, filterState)

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Temper.colors.pageBg)) {
            GreenTopBar("Tried (${bars.size})", onBack)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TemperTextField(placeholder = "Search bars…", value = search, onValueChange = { search = it }, modifier = Modifier.weight(1f))
                FilterButton(filterState.isActive, { showFilters = true })
            }
            if (bars.isEmpty()) {
                EmptyState(Icons.AutoMirrored.Filled.ListAlt, "No bars logged yet")
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 100.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filtered, key = { it.id }) { bar ->
                        BarCardView(bar = bar) { onOpenBar(bar) }
                    }
                }
            }
        }
        if (showFilters) {
            FilterSheet(
                state = filterState,
                context = FilterContext.TRIED,
                availableBrands = availableBrands,
                availableOrigins = availableOrigins,
                onDismiss = { showFilters = false },
            )
        }
    }
}

package com.dianahilton.temper.ui.wishlist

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.ui.components.FilterButton
import com.dianahilton.temper.ui.components.FilterContext
import com.dianahilton.temper.ui.components.FilterSheet
import com.dianahilton.temper.ui.components.FilterState
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.InlineTag
import com.dianahilton.temper.ui.components.SortOption
import com.dianahilton.temper.ui.components.TemperTextField
import com.dianahilton.temper.ui.components.applyWishlistFilters
import com.dianahilton.temper.ui.components.thumbGradient
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable

/**
 * The Want-to-Try list, ported from iOS `WishlistView`. A searchable list of
 * [WishlistCard]s; tapping one opens its detail (where edit / delete / mark-tried
 * live). The full filter sheet is deferred — search covers the common case.
 */
@Composable
fun WishlistScreen(
    viewModel: WishlistViewModel,
    onBack: () -> Unit,
    onOpenDetail: (WishlistItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsState()
    var search by remember { mutableStateOf("") }
    val filterState = remember { FilterState(SortOption.RECENTLY_ADDED) }
    var showFilters by remember { mutableStateOf(false) }
    val availableBrands = remember(state.items) { state.items.map { it.brand }.filter { it.isNotEmpty() }.distinct().sorted() }
    val availableOrigins = remember(state.items) { state.items.map { it.origin }.filter { it.isNotEmpty() }.distinct().sorted() }
    val filtered = applyWishlistFilters(state.items, search, filterState)

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Temper.colors.pageBg)) {
            GreenTopBar("Want to Try (${state.items.size})", onBack)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TemperTextField(placeholder = "Search wishlist…", value = search, onValueChange = { search = it }, modifier = Modifier.weight(1f))
                FilterButton(filterState.isActive, { showFilters = true })
            }
            if (state.items.isEmpty()) {
                EmptyState(Icons.Filled.BookmarkBorder, "Your wishlist is empty")
            } else {
                LazyColumn(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp, 0.dp, 20.dp, 100.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filtered, key = { it.id }) { item ->
                        WishlistCard(item) { onOpenDetail(item) }
                    }
                }
            }
        }
        if (showFilters) {
            FilterSheet(
                state = filterState,
                context = FilterContext.WISHLIST,
                availableBrands = availableBrands,
                availableOrigins = availableOrigins,
                onDismiss = { showFilters = false },
            )
        }
    }
}

@Composable
private fun WishlistCard(item: WishlistItem, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(16.dp))
            .noRippleClickable(onClick)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(88.dp).clip(RoundedCornerShape(12.dp)).background(item.type.thumbGradient()),
            contentAlignment = Alignment.BottomStart,
        ) {
            if (!item.photoURL.isNullOrEmpty()) {
                AsyncImage(model = item.photoURL, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Text(
                "WANT",
                fontSize = 8.sp, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier
                    .padding(6.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Temper.colors.orange)
                    .padding(horizontal = 5.dp, vertical = 3.dp),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.brand.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, color = Temper.colors.green, maxLines = 1)
                Text(item.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown, maxLines = 2)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.cacao > 0) InlineTag("${item.cacao}%")
                if (item.origin.isNotEmpty()) InlineTag(item.origin)
                InlineTag(item.type.raw)
            }
        }
    }
}

@Composable
internal fun EmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, message: String) {
    Column(
        Modifier.fillMaxSize().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = Temper.colors.green.copy(alpha = 0.4f), modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        Text(message, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
    }
}

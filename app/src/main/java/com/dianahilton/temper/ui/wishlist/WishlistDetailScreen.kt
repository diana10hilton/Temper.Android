package com.dianahilton.temper.ui.wishlist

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.data.util.prettyTimestamp
import com.dianahilton.temper.ui.components.SectionLabel
import com.dianahilton.temper.ui.components.SpecCell
import com.dianahilton.temper.ui.components.thumbGradient
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable

/**
 * Wishlist item detail, ported from iOS `WishlistDetailView`: a gradient/photo
 * hero with back/edit/delete circle buttons, a "Mark as Tried" CTA (promotes the
 * item via the Add/Edit screen), a 2-up spec grid, tasting-note chips, and notes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WishlistDetailScreen(
    item: WishlistItem,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onMarkTried: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(Temper.colors.pageBg)
            .verticalScroll(rememberScrollState()),
    ) {
        // Hero
        Box(Modifier.fillMaxWidth().height(280.dp).background(item.type.thumbGradient())) {
            if (!item.photoURL.isNullOrEmpty()) {
                AsyncImage(model = item.photoURL, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleButton(Icons.AutoMirrored.Filled.ArrowBack, onBack)
                Spacer(Modifier.weight(1f))
                CircleButton(Icons.Filled.Edit, onEdit)
                Spacer(Modifier.width(10.dp))
                CircleButton(Icons.Filled.Delete, onDelete)
            }
        }

        // Content sheet
        Column(
            Modifier
                .fillMaxWidth()
                .offset(y = (-24).dp)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Temper.colors.pageBg)
                .padding(22.dp)
                .padding(bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.brand.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.green)
                Text(item.name, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Temper.colors.brown)
            }

            // Mark as Tried CTA
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(Temper.colors.orange, Temper.colors.orangeLight)))
                    .noRippleClickable(onMarkTried)
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.CheckCircle, null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Mark as Tried", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }

            // Spec grid (2-up)
            val specs = buildList {
                add("Cacao" to if (item.cacao > 0) "${item.cacao}%" else "—")
                add("Type" to item.type.raw)
                add("Bean Origin" to item.origin.ifEmpty { "—" })
                add("Region" to item.region.ifEmpty { "—" })
                if (item.inclusions.isNotEmpty()) add("Inclusions" to item.inclusions)
                if (item.makerOrigin.isNotEmpty()) add("Maker" to item.makerOrigin)
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                specs.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { (label, value) -> SpecCell(label, value, Modifier.weight(1f)) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            if (item.tags.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("Tasting Notes")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item.tags.forEach { tag ->
                            Text(
                                tag,
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Temper.colors.lightBg)
                                    .border(1.dp, Temper.colors.border, RoundedCornerShape(20.dp))
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
            }

            if (item.notes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("Notes")
                    Text(
                        item.notes,
                        fontSize = 15.sp, color = Temper.colors.brown,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Temper.colors.card)
                            .border(1.dp, Temper.colors.border, RoundedCornerShape(12.dp))
                            .padding(14.dp),
                    )
                }
            }

            item.createdAt?.takeIf { it.isNotEmpty() }?.let {
                Text("Saved ${prettyTimestamp(it)}", fontSize = 11.sp, color = Temper.colors.earth.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun CircleButton(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.92f))
            .noRippleClickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color(0xFF1E1208), modifier = Modifier.size(18.dp))
    }
}

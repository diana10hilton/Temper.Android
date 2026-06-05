package com.dianahilton.temper.ui.home

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.util.PhotoCache
import com.dianahilton.temper.data.util.prettyTastedDate
import com.dianahilton.temper.data.util.prettyTimestamp
import com.dianahilton.temper.ui.components.thumbGradient
import com.dianahilton.temper.ui.components.ScoreBreakdownView
import com.dianahilton.temper.ui.components.SectionLabel
import com.dianahilton.temper.ui.components.SpecCell
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable
import java.util.Locale

/**
 * The read-only tasting detail, ported from iOS `BarDetailView`: a swipeable photo
 * hero with circular back/share/edit/delete buttons, the big green rating card, the
 * per-axis [ScoreBreakdownView], a spec grid, tasting-note chips, free-text notes,
 * and the "Logged …" timestamp. The content sheet is pulled up 24dp over the hero's
 * bottom edge with rounded top corners, exactly like iOS.
 *
 * [onEdit] opens the edit wizard (AddBarView) — wired in slice 4c-ii; until then the
 * pencil is a no-op stub. [onDelete] removes the bar (the caller's ViewModel owns the
 * optimistic local removal + remote delete). Sharing exports the tasting as text; iOS
 * renders a tasting-card image, which is a deferred polish. The public-bar like/comment
 * bar is deferred to the community slice (4e), which ports CommentsView/LikesListView.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BarDetailScreen(
    bar: ChocolateBar,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showFullPhoto by remember { mutableStateOf(false) }

    // Main photo first, then any extras — so a bar saved with extras but no main photo
    // doesn't lead with a blank gradient slide (mirrors iOS `galleryURLsForBar`).
    // Entries are Coil models: cloud-URL strings, plus (for an offline-saved bar with no
    // URL yet) the local cache File so the detail shows its photo too.
    val galleryURLs = remember(bar.photoURL, bar.photoURLs, bar.photoFileName) {
        buildList<Any> {
            bar.photoURL?.takeIf { it.isNotEmpty() }?.let { add(it) }
            addAll(bar.photoURLs.filter { it.isNotEmpty() })
            if (isEmpty()) bar.photoFileName?.let { add(PhotoCache.fileFor(it)) }
        }
    }
    val pagerState = rememberPagerState(pageCount = { galleryURLs.size.coerceAtLeast(1) })

    Box(
        modifier
            .fillMaxSize()
            .background(Temper.colors.pageBg)
            // Swallow taps so they don't fall through to the still-composed home tab
            // behind this overlay.
            .noRippleClickable {},
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            // Hero
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(280.dp),
            ) {
                PhotoGallery(
                    urls = galleryURLs,
                    type = bar.type,
                    pagerState = pagerState,
                    onTap = { if (galleryURLs.isNotEmpty()) showFullPhoto = true },
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleButton(Icons.Filled.ChevronLeft, "Back", onBack)
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircleButton(Icons.Filled.IosShare, "Share") { shareBar(context, bar) }
                        CircleButton(Icons.Filled.Edit, "Edit", onEdit)
                        CircleButton(Icons.Filled.Delete, "Delete") { showDeleteDialog = true }
                    }
                }
            }

            // Content sheet, pulled up over the hero's bottom edge.
            Column(
                Modifier
                    .fillMaxWidth()
                    .offset(y = (-24).dp)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(Temper.colors.pageBg)
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(bar.brand.uppercase(), style = Temper.type.sectionLabel, color = Temper.colors.green)
                    Text(
                        bar.name,
                        style = Temper.type.screenTitle.copy(fontSize = 28.sp),
                        color = Temper.colors.brown,
                    )
                }

                // Rating card
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Temper.colors.green, Temper.colors.greenDark),
                                start = Offset.Zero,
                                end = Offset.Infinite,
                            ),
                        )
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("YOUR RATING", style = Temper.type.label, color = Color.White.copy(alpha = 0.85f))
                    Text(
                        String.format(Locale.US, "%.1f", bar.rating),
                        style = Temper.type.ratingHuge.copy(fontSize = 54.sp),
                        color = Color.White,
                    )
                }

                ScoreBreakdownView(
                    look = bar.scoreLook,
                    aroma = bar.scoreAroma,
                    flavor = bar.scoreFlavor,
                    texture = bar.scoreTexture,
                    finish = bar.scoreFinish,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Spec grid (2-up), matching the iOS LazyVGrid order.
                val specs = buildList {
                    add("Cacao" to if (bar.cacao > 0) "${bar.cacao}%" else "—")
                    add("Type" to bar.type.raw)
                    add("Bean Origin" to bar.origin.ifEmpty { "—" })
                    add("Region" to bar.region.ifEmpty { "—" })
                    if (bar.inclusions.isNotEmpty()) add("Inclusions" to bar.inclusions)
                    if (bar.makerOrigin.isNotEmpty()) add("Maker" to bar.makerOrigin)
                    add("Tasted" to prettyTastedDate(bar.date))
                    add("Public" to if (bar.isPublic) "Yes — shared" else "Private")
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    specs.chunked(2).forEach { rowSpecs ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowSpecs.forEach { (label, value) ->
                                SpecCell(label, value, Modifier.weight(1f))
                            }
                            if (rowSpecs.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }

                // Public-bar like & comment bar → deferred to the community slice (4e).

                if (bar.tags.isNotEmpty()) {
                    DetailSection("Tasting Notes") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            bar.tags.forEach { tag -> TagChip(tag) }
                        }
                    }
                }

                if (bar.notes.isNotEmpty()) {
                    DetailSection("Notes") {
                        Text(
                            bar.notes,
                            style = Temper.type.body.copy(fontSize = 15.sp, lineHeight = 21.sp),
                            color = Temper.colors.brown,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Temper.colors.card)
                                .border(Temper.dimens.hairline, Temper.colors.border, RoundedCornerShape(12.dp))
                                .padding(14.dp),
                        )
                    }
                }

                bar.createdAt?.takeIf { it.isNotEmpty() }?.let { ts ->
                    Text(
                        "Logged ${prettyTimestamp(ts)}",
                        style = Temper.type.caption.copy(fontSize = 11.sp),
                        color = Temper.colors.earth.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (showFullPhoto && galleryURLs.isNotEmpty()) {
            FullScreenPhotoViewer(
                urls = galleryURLs,
                startIndex = if (galleryURLs.size > 1) pagerState.currentPage else 0,
                onDismiss = { showFullPhoto = false },
            )
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete this bar?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDelete()
                }) {
                    Text("Delete", color = Temper.colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            },
        )
    }
}

/** Swipeable photo hero: pager + page dots for multiple photos, a single image for
 *  one, and the type gradient alone when there are none (mirrors iOS `photoGallery`). */
@Composable
private fun PhotoGallery(
    urls: List<Any>,
    type: ChocolateType,
    pagerState: PagerState,
    onTap: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(type.thumbGradient())
            .noRippleClickable(onTap),
    ) {
        when {
            urls.size == 1 -> AsyncImage(
                model = urls[0],
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            urls.size > 1 -> {
                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                    AsyncImage(
                        model = urls[page],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    repeat(urls.size) { i ->
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (i == pagerState.currentPage) Color.White
                                    else Color.White.copy(alpha = 0.4f),
                                ),
                        )
                    }
                }
            }
        }
    }
}

/** Tap-to-dismiss full-screen photo viewer. iOS adds pinch-zoom (deferred polish);
 *  this shows the photo(s) fit-to-screen on black with a close button. */
@Composable
private fun FullScreenPhotoViewer(urls: List<Any>, startIndex: Int, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .noRippleClickable(onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        if (urls.size > 1) {
            val state = rememberPagerState(
                initialPage = startIndex.coerceIn(0, urls.size - 1),
                pageCount = { urls.size },
            )
            HorizontalPager(state = state, modifier = Modifier.fillMaxSize()) { page ->
                AsyncImage(
                    model = urls[page],
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            AsyncImage(
                model = urls.first(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
            )
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(16.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.2f))
                .noRippleClickable(onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Close, "Close", tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

/** A titled content block: [SectionLabel] over its content (iOS `section`). */
@Composable
private fun DetailSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel(title)
        content()
    }
}

/** One tasting-note pill in the detail (iOS uses a 20pt-radius lightBg capsule). */
@Composable
private fun TagChip(tag: String) {
    Text(
        tag,
        style = Temper.type.bodySemibold,
        color = Temper.colors.earth,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Temper.colors.lightBg)
            .border(Temper.dimens.hairline, Temper.colors.border, RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

/** 40dp white circular icon button on the hero (iOS `circleBtn`): dark glyph, soft
 *  drop shadow, readable over any photo in both light/dark mode. */
@Composable
private fun CircleButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .shadow(4.dp, CircleShape)
            .background(Color.White.copy(alpha = 0.92f), CircleShape)
            .noRippleClickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription,
            tint = Color(0xFF1E1208),
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Share the tasting as plain text (iOS renders an image card — deferred). */
private fun shareBar(context: Context, bar: ChocolateBar) {
    val parts = buildList {
        add("${bar.brand} ${bar.name} — ${String.format(Locale.US, "%.1f", bar.rating)}/10")
        if (bar.cacao > 0) add("${bar.cacao}% cacao")
        if (bar.origin.isNotEmpty()) add(bar.origin)
        if (bar.notes.isNotEmpty()) add("Notes: ${bar.notes}")
        add("Logged on Temper")
    }
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, parts.joinToString("\n"))
    }
    context.startActivity(Intent.createChooser(sendIntent, null))
}

package com.dianahilton.temper.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.util.PhotoCache
import com.dianahilton.temper.ui.theme.Temper
import java.util.Locale

/**
 * Derive a thumbnail URL from a full photo URL by inserting `_thumb` before `.jpg`,
 * preserving any `?query`. Ported from iOS `BarCardView.thumbnailURL`.
 * e.g. ".../barid.jpg?t=123" → ".../barid_thumb.jpg?t=123".
 */
fun thumbnailURL(urlString: String): String {
    val qIdx = urlString.indexOf('?')
    return if (qIdx >= 0) {
        val path = urlString.substring(0, qIdx)
        val query = urlString.substring(qIdx)
        path.replace(".jpg", "_thumb.jpg") + query
    } else {
        urlString.replace(".jpg", "_thumb.jpg")
    }
}

/**
 * The horizontal tasting-log card, ported from iOS `BarCardView`: an 88pt photo
 * thumbnail (type-gradient placeholder + type badge) beside the brand, name, big
 * rating, and a scrolling row of inline tags (cacao %, origin, first note).
 *
 * Android has no local photo cache yet, so the photo priority collapses from iOS's
 * "local → cloud thumbnail → full → gradient" to "cloud thumbnail → full → gradient".
 * [onClick] navigates to the bar detail in a later slice; it defaults to a no-op so
 * the card is reusable wherever a tap target isn't wired yet.
 */
@Composable
fun BarCardView(
    bar: ChocolateBar,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Temper.radii.large))
            .background(Temper.colors.card)
            .border(Temper.dimens.hairline, Temper.colors.border, RoundedCornerShape(Temper.radii.large))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarThumbnail(bar.photoURL, bar.photoFileName, bar.type, Modifier.size(88.dp))
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        bar.brand.uppercase(),
                        style = Temper.type.microLabel,
                        color = Temper.colors.green,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        bar.name,
                        style = Temper.type.cardTitle,
                        color = Temper.colors.brown,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    String.format(Locale.US, "%.1f", bar.rating),
                    style = Temper.type.ratingLarge,
                    color = Temper.colors.orange,
                )
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (bar.cacao > 0) InlineTag("${bar.cacao}%")
                if (bar.origin.isNotEmpty()) InlineTag(bar.origin)
                bar.tags.firstOrNull()?.let { InlineTag(it) }
            }
        }
    }
}

/**
 * 88pt rounded thumbnail: the type gradient shows through until a photo loads. We
 * try the `_thumb` variant first and, on a load error, fall back once to the full
 * URL — mirroring iOS's `ThumbnailAsyncImage` (minus its persisted 404 cache, which
 * is a deferred optimization). The type badge sits in the bottom-left corner.
 */
@Composable
private fun BarThumbnail(
    photoURL: String?,
    photoFileName: String?,
    type: ChocolateType,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(Temper.radii.card))
            .background(type.thumbGradient()),
        contentAlignment = Alignment.BottomStart,
    ) {
        when {
            photoURL != null -> {
                var useFull by remember(photoURL) { mutableStateOf(false) }
                AsyncImage(
                    model = if (useFull) photoURL else thumbnailURL(photoURL),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                    onState = { state ->
                        if (state is AsyncImagePainter.State.Error && !useFull) useFull = true
                    },
                )
            }
            // No cloud URL yet (an offline-saved bar) → render the local cache file.
            photoFileName != null -> AsyncImage(
                model = PhotoCache.fileFor(photoFileName),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
        // No align modifier → positioned by the Box's BottomStart contentAlignment.
        Text(
            type.raw.uppercase(),
            style = Temper.type.badge,
            color = Color.White,
            modifier = Modifier
                .padding(7.dp)
                .clip(RoundedCornerShape(Temper.radii.badge))
                .background(type.badgeColor())
                .padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

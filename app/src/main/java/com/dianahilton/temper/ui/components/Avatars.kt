package com.dianahilton.temper.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dianahilton.temper.ui.theme.Temper

/**
 * Initials for a user avatar fallback, ported verbatim from iOS `initialsFor`
 * (Services.swift): the trimmed display name wins; an empty name falls back to the
 * username (or "?"). Two-or-more words → first letters of the first two words;
 * otherwise the first two characters of the source. Always upper-cased.
 */
fun initialsFor(displayName: String?, username: String? = null): String {
    val name = displayName?.trim().orEmpty()
    val source = name.ifEmpty { username ?: "?" }
    val parts = source.split(" ").filter { it.isNotEmpty() }
    return if (parts.size >= 2) {
        "${parts[0].first()}${parts[1].first()}".uppercase()
    } else {
        source.take(2).uppercase()
    }
}

/**
 * Circular user avatar: the remote [avatarUrl] cropped to fill, or an
 * [initialsFor]-derived monogram on a solid [background] when there's no photo —
 * the pattern iOS repeats inline across comment/like/mention rows (a `TC.orange`
 * circle with white initials). A failed image load shows the bare [background],
 * matching iOS's AsyncImage placeholder.
 */
@Composable
fun InitialsAvatar(
    avatarUrl: String?,
    displayName: String?,
    username: String?,
    size: Dp,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    background: Color = Temper.colors.orange,
) {
    Box(
        modifier.size(size).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (!avatarUrl.isNullOrEmpty()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                initialsFor(displayName, username),
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
    }
}

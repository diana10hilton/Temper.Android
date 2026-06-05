package com.dianahilton.temper.ui.community

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.model.AffiliateOffer
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.data.util.prettyTimestamp
import com.dianahilton.temper.ui.components.ScoreBreakdownView
import com.dianahilton.temper.ui.components.SectionLabel
import com.dianahilton.temper.ui.components.SpecCell
import com.dianahilton.temper.ui.components.thumbGradient
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.cardStyle
import com.dianahilton.temper.ui.theme.noRippleClickable
import java.util.Locale

// The filled-heart "liked" tint — iOS uses the system `.red` on this bar.
private val HeartRed = Color(0xFFFF3B30)

/**
 * Read-only detail for a community feed post, ported from iOS
 * `CommunityBarDetailView`: hero photo, a big green rating block, the spec grid,
 * the score breakdown, the like/comment bar, author line, tasting notes, and the
 * moderator-curated affiliate "Shop" link. Report, share, and remove-from-feed are
 * deferred per plan.
 *
 * Like/comment state is owned by [CommunityViewModel] and threaded in: [onAppear]
 * lazily loads this bar's counts (iOS does this in the view's `.task`), [onToggleLike]
 * flips the heart, and tapping the like count / comment opens the lists via
 * [onShowLikes] / [onShowComments].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunityBarDetailScreen(
    entry: DBCommunityEntry,
    saved: Boolean,
    liked: Boolean,
    likeCount: Int,
    commentCount: Int,
    onBack: () -> Unit,
    onToggleSave: () -> Unit,
    onToggleLike: () -> Unit,
    onShowLikes: () -> Unit,
    onShowComments: () -> Unit,
    onAppear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val type = ChocolateType.fromRaw(entry.chocolate_type)
    val heroUrl = entry.allPhotoURLs.firstOrNull()
    LaunchedEffect(entry.id) { onAppear() }

    Column(
        modifier
            .fillMaxSize()
            .background(Temper.colors.pageBg)
            .verticalScroll(rememberScrollState()),
    ) {
        // Hero + top action buttons
        Box(Modifier.fillMaxWidth().height(280.dp).background(type.thumbGradient())) {
            heroUrl?.let {
                AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleButton(Icons.AutoMirrored.Filled.ArrowBack, onBack)
                Spacer(Modifier.weight(1f))
                CircleButton(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, onToggleSave)
            }
        }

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
                Text(entry.brand.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Temper.colors.green)
                Text(entry.name, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Temper.colors.brown)
            }

            // Green rating block
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(Temper.colors.green, Temper.colors.greenDark)))
                    .padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("RATING", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.85f))
                Text(String.format(Locale.US, "%.1f", entry.rating), fontSize = 54.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            }

            // Specs grid (2-up)
            val specs = listOf(
                "Cacao" to if (entry.cacao > 0) "${entry.cacao}%" else "—",
                "Type" to type.raw,
                "Origin" to entry.origin.ifEmpty { "—" },
                "Region" to entry.region.ifEmpty { "—" },
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                specs.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { (label, value) -> SpecCell(label, value, Modifier.weight(1f)) }
                    }
                }
            }

            ScoreBreakdownView(
                look = entry.score_look, aroma = entry.score_aroma, flavor = entry.score_flavor,
                texture = entry.score_texture, finish = entry.score_finish,
                modifier = Modifier.fillMaxWidth(),
            )

            // Like & comment bar
            Row(
                Modifier.fillMaxWidth().cardStyle(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (liked) HeartRed else Temper.colors.earth,
                        modifier = Modifier.size(18.dp).noRippleClickable(onToggleLike),
                    )
                    if (likeCount > 0) {
                        Text(
                            "$likeCount ${if (likeCount == 1) "like" else "likes"}",
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth,
                            modifier = Modifier.noRippleClickable(onShowLikes),
                        )
                    } else {
                        Text("Like", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.noRippleClickable(onShowComments),
                ) {
                    Icon(Icons.Filled.ChatBubbleOutline, contentDescription = "Comment", tint = Temper.colors.earth, modifier = Modifier.size(18.dp))
                    Text(
                        if (commentCount > 0) "$commentCount" else "Comment",
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth,
                    )
                }
            }

            // Affiliate shop link
            if (!entry.affiliate_url.isNullOrEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Temper.colors.green)
                        .noRippleClickable {
                            AffiliateOffer.resolveURL(entry.affiliate_url)?.let { url ->
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.ShoppingBag, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Shop this bar", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }

            // Tasting notes
            val tags = entry.tags.orEmpty()
            if (tags.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("Tasting Notes")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tags.forEach { tag ->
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

            // Notes
            entry.notes?.takeIf { it.isNotEmpty() }?.let { notes ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("Notes")
                    Text(
                        notes,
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

            // Author
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Temper.colors.earth), contentAlignment = Alignment.Center) {
                    if (!entry.user_avatar.isNullOrEmpty()) {
                        AsyncImage(model = entry.user_avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                Column {
                    entry.user_name?.let { Text(it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown) }
                    entry.created_at?.let { Text("Shared ${prettyTimestamp(it)}", fontSize = 11.sp, color = Temper.colors.earth) }
                }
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

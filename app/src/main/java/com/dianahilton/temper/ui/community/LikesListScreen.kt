package com.dianahilton.temper.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.model.LikeWithUser
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.InitialsAvatar
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable

/**
 * The "who liked this bar" list, ported from iOS `LikesListView`: an avatar + name
 * row per liker (newest first), a "You" badge on the current user, and empty/error/
 * loading states. iOS rows push to the user's profile; that screen isn't ported yet,
 * so rows are non-navigating here (the chevron is dropped) until it lands.
 */
@Composable
fun LikesListScreen(
    barId: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LikesViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val currentUserId = remember { AuthRepository.currentUserId() }
    LaunchedEffect(barId) { viewModel.start(barId) }

    val count = state.likes.size
    Column(modifier.fillMaxSize().background(Temper.colors.pageBg)) {
        GreenTopBar("$count ${if (count == 1) "Like" else "Likes"}", onClose)
        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Temper.colors.green)
            }
            state.loadError -> Message(
                icon = { Icon(Icons.Outlined.WarningAmber, null, tint = Temper.colors.orange.copy(alpha = 0.5f), modifier = Modifier.size(36.dp)) },
                title = "Couldn't load likes",
                subtitle = "Please check your connection and try again.",
                action = "Try Again" to viewModel::load,
            )
            state.likes.isEmpty() -> Message(
                icon = { Icon(Icons.Filled.FavoriteBorder, null, tint = Temper.colors.earth.copy(alpha = 0.3f), modifier = Modifier.size(36.dp)) },
                title = "No likes yet",
                subtitle = "Be the first to like this bar!",
            )
            else -> LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
                items(state.likes, key = { it.userId }) { like ->
                    LikeRow(like, isSelf = currentUserId?.equals(like.userId, ignoreCase = true) == true)
                }
            }
        }
    }
}

@Composable
private fun LikeRow(like: LikeWithUser, isSelf: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        InitialsAvatar(like.avatarUrl, like.displayName, like.username, size = 44.dp, fontSize = 14.sp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val name = like.displayName.ifEmpty { like.username ?: "Taster" }
            Text(name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
            like.username?.let { Text("@$it", fontSize = 13.sp, color = Temper.colors.earth) }
        }
        if (isSelf) {
            Text(
                "You", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Temper.colors.green.copy(alpha = 0.1f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun Message(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    action: Pair<String, () -> Unit>? = null,
) {
    Column(
        Modifier.fillMaxSize().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon()
        Spacer(Modifier.height(12.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, fontSize = 13.sp, color = Temper.colors.earth)
        action?.let { (label, onClick) ->
            Spacer(Modifier.height(8.dp))
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Temper.colors.green, modifier = Modifier.noRippleClickable(onClick))
        }
    }
}

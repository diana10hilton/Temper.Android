package com.dianahilton.temper.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PersonAddAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.model.NotificationItem
import com.dianahilton.temper.data.model.NotificationKind
import com.dianahilton.temper.data.util.prettyTimestamp
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.theme.Temper

/**
 * The activity feed, ported from iOS `NotificationsView`: a list of likes,
 * comments, follows, and @mentions. Read-only for now — tapping through to the
 * referenced bar/profile is deferred to its navigation slice.
 */
@Composable
fun NotificationsScreen(
    username: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotificationsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(Unit) { viewModel.load(username) }

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg)) {
        GreenTopBar("Notifications", onBack)
        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Temper.colors.green)
            }
            state.items.isEmpty() -> Empty(state.error)
            else -> LazyColumn(
                contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 40.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(state.items, key = { it.id }) { NotificationRow(it) }
            }
        }
    }
}

@Composable
private fun NotificationRow(item: NotificationItem) {
    Row(
        Modifier.fillMaxSize().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Temper.colors.earth), contentAlignment = Alignment.Center) {
            if (!item.actorAvatar.isNullOrEmpty()) {
                AsyncImage(model = item.actorAvatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(initials(item.actorName), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(notificationText(item), fontSize = 14.sp, color = Temper.colors.brown)
            Text(prettyTimestamp(item.createdAt), fontSize = 11.sp, color = Temper.colors.earth)
        }
        Icon(kindIcon(item.kind), null, tint = kindTint(item.kind), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Empty(error: Boolean) {
    Column(
        Modifier.fillMaxSize().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Notifications, null, tint = Temper.colors.green.copy(alpha = 0.3f), modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            if (error) "Couldn't load notifications" else "No notifications yet",
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown,
        )
    }
}

private fun notificationText(item: NotificationItem): String = when (val k = item.kind) {
    is NotificationKind.Like -> "${item.actorName} liked your ${item.barName}"
    is NotificationKind.Comment -> "${item.actorName} commented on ${item.barName}: ${k.content}"
    is NotificationKind.Follow -> "${item.actorName} started following you"
    is NotificationKind.Mention -> "${item.actorName} mentioned you on ${item.barName}: ${k.content}"
}

private fun kindIcon(kind: NotificationKind): ImageVector = when (kind) {
    is NotificationKind.Like -> Icons.Filled.Favorite
    is NotificationKind.Comment -> Icons.Filled.ChatBubbleOutline
    is NotificationKind.Follow -> Icons.Filled.PersonAddAlt
    is NotificationKind.Mention -> Icons.Filled.AlternateEmail
}

private fun kindTint(kind: NotificationKind): Color =
    if (kind is NotificationKind.Like) Color(0xFFE0245E) else Color(0xFF5C4030)

private fun initials(name: String): String {
    val parts = name.trim().split(" ").filter { it.isNotEmpty() }
    return when {
        parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
        parts.isNotEmpty() -> parts[0].take(2).uppercase()
        else -> "?"
    }
}

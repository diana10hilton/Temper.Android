package com.dianahilton.temper.ui.community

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.ArrowCircleUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.model.CommentWithUser
import com.dianahilton.temper.data.model.UserSearchResult
import com.dianahilton.temper.data.util.relativeShort
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.InitialsAvatar
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable

/**
 * The comments thread for a community post, ported from iOS `CommentsView`: a
 * scrollable list (oldest first), an @mention-aware input bar, delete-your-own with
 * a confirmation, and empty/error/loading states. [onCommentCountChanged] reports the
 * live count back so the detail's comment badge stays in sync, mirroring iOS writing
 * straight into `DataManager.commentCounts`.
 */
@Composable
fun CommentsScreen(
    barId: String,
    barName: String,
    onClose: () -> Unit,
    onCommentCountChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CommentsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val currentUserId = remember { AuthRepository.currentUserId() }
    var deleteTarget by remember { mutableStateOf<CommentWithUser?>(null) }

    LaunchedEffect(barId) { viewModel.start(barId) }
    // Keep the host's per-bar comment count current once a real load has landed.
    LaunchedEffect(state.loaded, state.comments.size) {
        if (state.loaded) onCommentCountChanged(state.comments.size)
    }

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg)) {
        GreenTopBar(barName, onClose)
        Column(Modifier.weight(1f).fillMaxWidth().imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isLoading -> Centered { CircularProgressIndicator(color = Temper.colors.green) }
                    state.loadError -> CommentsMessage(
                        icon = { Icon(Icons.Outlined.WarningAmber, null, tint = Temper.colors.orange.copy(alpha = 0.5f), modifier = Modifier.size(40.dp)) },
                        title = "Couldn't load comments",
                        subtitle = "Please check your connection and try again.",
                        action = "Try Again" to viewModel::load,
                    )
                    state.comments.isEmpty() -> CommentsMessage(
                        icon = { Icon(Icons.AutoMirrored.Filled.Comment, null, tint = Temper.colors.green.copy(alpha = 0.3f), modifier = Modifier.size(40.dp)) },
                        title = "No comments yet",
                        subtitle = "Be the first to comment!",
                    )
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(state.comments, key = { it.id }) { comment ->
                            CommentRow(
                                comment = comment,
                                isOwn = currentUserId?.equals(comment.userId, ignoreCase = true) == true,
                                onDelete = { deleteTarget = comment },
                            )
                        }
                    }
                }
            }

            if (state.mentionResults.isNotEmpty()) {
                MentionSuggestions(state.mentionResults, onPick = viewModel::insertMention)
            }

            InputBar(
                draft = state.draft,
                isSending = state.isSending,
                onDraftChange = viewModel::onDraftChange,
                onSend = viewModel::send,
            )
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete comment?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(target)
                    deleteTarget = null
                }) { Text("Delete", color = Temper.colors.danger) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }

    state.actionError?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissActionError,
            title = { Text("Error") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = viewModel::dismissActionError) { Text("OK") } },
        )
    }
}

@Composable
private fun CommentRow(comment: CommentWithUser, isOwn: Boolean, onDelete: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InitialsAvatar(comment.avatarUrl, comment.displayName, comment.username, size = 30.dp, fontSize = 10.sp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(comment.displayName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown)
                    comment.username?.let { Text("@$it", fontSize = 11.sp, color = Temper.colors.earth) }
                    Spacer(Modifier.weight(1f))
                    Text(relativeShort(comment.createdAt), fontSize = 11.sp, color = Temper.colors.earth.copy(alpha = 0.6f))
                }
                Text(comment.content, fontSize = 14.sp, color = Temper.colors.brown)
            }
            if (isOwn) {
                Icon(
                    Icons.Filled.Delete, contentDescription = "Delete",
                    tint = Temper.colors.earth.copy(alpha = 0.4f),
                    modifier = Modifier.size(16.dp).noRippleClickable(onDelete),
                )
            }
        }
        Box(Modifier.fillMaxWidth().padding(start = 56.dp).height(0.5.dp).background(Temper.colors.border))
    }
}

@Composable
private fun MentionSuggestions(results: List<UserSearchResult>, onPick: (UserSearchResult) -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .heightIn(max = 150.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Temper.colors.card)
            .border(1.dp, Temper.colors.border, RoundedCornerShape(12.dp))
            .verticalScroll(rememberScrollState()),
    ) {
        results.forEach { user ->
            Row(
                Modifier.fillMaxWidth().noRippleClickable { onPick(user) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InitialsAvatar(user.avatarUrl, user.displayName, user.username, size = 28.dp, fontSize = 10.sp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(user.displayName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
                    user.username?.let { Text("@$it", fontSize = 12.sp, color = Temper.colors.earth) }
                }
            }
        }
    }
}

@Composable
private fun InputBar(draft: String, isSending: Boolean, onDraftChange: (String) -> Unit, onSend: () -> Unit) {
    val canSend = draft.trim().isNotEmpty() && !isSending
    Row(
        Modifier.fillMaxWidth().background(Temper.colors.pageBg).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(Temper.colors.card)
                .border(1.dp, Temper.colors.border, RoundedCornerShape(20.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (draft.isEmpty()) {
                Text("Add a comment...", fontSize = 15.sp, color = Temper.colors.earth.copy(alpha = 0.6f))
            }
            BasicTextField(
                value = draft,
                onValueChange = onDraftChange,
                maxLines = 4,
                textStyle = TextStyle(fontSize = 15.sp, color = Temper.colors.brown),
                cursorBrush = SolidColor(Temper.colors.green),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (isSending) {
            CircularProgressIndicator(color = Temper.colors.green, modifier = Modifier.size(28.dp))
        } else {
            Icon(
                Icons.Filled.ArrowCircleUp,
                contentDescription = "Send",
                tint = if (canSend) Temper.colors.green else Temper.colors.earth.copy(alpha = 0.3f),
                modifier = Modifier.size(32.dp).then(if (canSend) Modifier.noRippleClickable(onSend) else Modifier),
            )
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun CommentsMessage(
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

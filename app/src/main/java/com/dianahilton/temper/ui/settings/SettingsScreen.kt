package com.dianahilton.temper.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.billing.BillingManager
import com.dianahilton.temper.data.model.UserProfile
import com.dianahilton.temper.data.offline.OfflineQueue
import com.dianahilton.temper.data.repo.ProfileRepository
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.SectionLabel
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.cardStyle
import com.dianahilton.temper.ui.theme.noRippleClickable
import kotlinx.coroutines.launch

private const val PRIVACY_URL = "https://temper-confirmation.netlify.app/privacy"

/**
 * Settings, ported from iOS `SettingsView` — focused on the account essentials:
 * a profile summary, the Privacy Policy link, Sign Out, and Delete Account (both
 * server-side via [ProfileRepository.deleteAccount], then routed through the host's
 * real sign-out). Profile/email/password editing, avatar upload, appearance, and
 * the Pro / Moderation entry points are deferred to their own slices.
 */
@Composable
fun SettingsScreen(
    profile: UserProfile,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    onUpgrade: () -> Unit,
    onOpenModeration: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPro by BillingManager.isPro.collectAsState()
    var showSignOut by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    val stuckCount by OfflineQueue.stuckCount.collectAsState()
    var showClearStuck by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg)) {
        GreenTopBar("Settings", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).padding(bottom = 50.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            // Profile summary
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Profile")
                Row(
                    Modifier.fillMaxWidth().cardStyle(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(Modifier.size(64.dp).clip(CircleShape).background(Temper.colors.orange), contentAlignment = Alignment.Center) {
                        if (!profile.avatarURL.isNullOrEmpty()) {
                            AsyncImage(model = profile.avatarURL, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Text(profile.initials.ifEmpty { "?" }, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(profile.displayName.ifEmpty { "Taster" }, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown)
                        profile.username?.takeIf { it.isNotEmpty() }?.let {
                            Text("@$it", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green)
                        }
                        Text(profile.email, fontSize = 12.sp, color = Temper.colors.earth)
                    }
                }
            }

            // Temper Pro — active status (manage in Play) or the upgrade entry.
            if (isPro) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Temper.colors.orange.copy(alpha = 0.08f))
                        .border(1.dp, Temper.colors.orange.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                        .noRippleClickable {
                            val url = "https://play.google.com/store/account/subscriptions" +
                                "?sku=${BillingManager.PRODUCT_ID}&package=${context.packageName}"
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, tint = Temper.colors.orange, modifier = Modifier.size(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Temper Pro", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown)
                        Text("Active · Manage in Google Play", fontSize = 12.sp, color = Temper.colors.earth)
                    }
                }
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Temper.colors.orange.copy(alpha = 0.08f))
                        .border(1.dp, Temper.colors.orange.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                        .noRippleClickable(onUpgrade)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, tint = Temper.colors.orange, modifier = Modifier.size(18.dp))
                    Text("Upgrade to Temper Pro", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Temper.colors.orange)
                }
            }

            // Moderation (moderators/admins only)
            if (profile.isModerator) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Temper.colors.green.copy(alpha = 0.08f))
                        .border(1.dp, Temper.colors.green.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                        .noRippleClickable(onOpenModeration)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.Shield, null, tint = Temper.colors.green, modifier = Modifier.size(18.dp))
                    Text("Moderation Dashboard", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Temper.colors.green)
                }
            }

            // Offline sync recovery — shown only when writes are stuck after repeated
            // retries (iOS surfaces a "stuck syncs" clear in Settings).
            if (stuckCount > 0) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabel("Sync")
                    Row(
                        Modifier.fillMaxWidth().cardStyle(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Filled.SyncProblem, null, tint = Temper.colors.danger, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "$stuckCount ${if (stuckCount == 1) "change" else "changes"} couldn't sync",
                                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown,
                            )
                            Text("They failed to upload after several tries.", fontSize = 12.sp, color = Temper.colors.earth)
                        }
                    }
                    OutlineAction("Clear stuck syncs", Temper.colors.danger) { showClearStuck = true }
                }
            }

            // Privacy Policy
            OutlineAction("Privacy Policy", Temper.colors.green) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) }
            }

            // Sign Out
            OutlineAction("Sign Out", Temper.colors.danger) { showSignOut = true }

            // Delete Account
            Box(
                Modifier.fillMaxWidth().noRippleClickable { if (!isDeleting) showDelete = true }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isDeleting) {
                    CircularProgressIndicator(color = Temper.colors.danger, modifier = Modifier.size(22.dp))
                } else {
                    Text("Delete Account", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.danger.copy(alpha = 0.7f))
                }
            }
        }
    }

    if (showSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            message = "You'll need to sign in again to access your bars.",
            confirmLabel = "Sign Out",
            onConfirm = { showSignOut = false; onSignOut() },
            onDismiss = { showSignOut = false },
        )
    }
    if (showDelete) {
        ConfirmDialog(
            title = "Delete Account?",
            message = "This will permanently delete all your bars, photos, and account data. This cannot be undone.",
            confirmLabel = "Delete My Account",
            onConfirm = { showDelete = false; showDeleteConfirm = true },
            onDismiss = { showDelete = false },
        )
    }
    if (showDeleteConfirm) {
        ConfirmDialog(
            title = "Are you sure?",
            message = "Yes, this permanently deletes everything.",
            confirmLabel = "Yes, Delete Everything",
            onConfirm = {
                showDeleteConfirm = false
                val uid = AuthRepository.currentUserId()
                if (uid != null) {
                    isDeleting = true
                    scope.launch {
                        runCatching { ProfileRepository.deleteAccount(uid) }
                        isDeleting = false
                        onSignOut()
                    }
                }
            },
            onDismiss = { showDeleteConfirm = false },
        )
    }
    if (showClearStuck) {
        ConfirmDialog(
            title = "Clear stuck syncs?",
            message = "This discards the changes that couldn't sync after repeated tries. Anything already saved to the cloud is unaffected.",
            confirmLabel = "Clear",
            onConfirm = { showClearStuck = false; OfflineQueue.clearStuckPendingOps() },
            onDismiss = { showClearStuck = false },
        )
    }
}

@Composable
private fun OutlineAction(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
            .noRippleClickable(onClick)
            .padding(vertical = 16.dp),
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel, color = Temper.colors.danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

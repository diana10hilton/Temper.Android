package com.dianahilton.temper.ui.pro

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dianahilton.temper.data.billing.BillingManager
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.noRippleClickable

private const val TERMS_URL = "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/"
private const val PRIVACY_URL = "https://temper-confirmation.netlify.app/privacy"

/**
 * The Temper Pro paywall, ported from iOS `ProUpgradeView`. Presented as a modal
 * card over a scrim. The Subscribe / Restore actions are intentionally inert here —
 * the real Google Play Billing purchase + restore (and the live, localized price)
 * land in Step 5; entitlement is read server-side regardless. [onSkip] is the
 * "Continue without AI" path shown when the paywall is reached from the AI gate.
 */
@Composable
fun ProUpgradeScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onSkip: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val openUrl: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    val price by BillingManager.formattedPrice.collectAsState()
    val purchasing by BillingManager.isPurchasing.collectAsState()
    val purchaseError by BillingManager.purchaseError.collectAsState()
    val isPro by BillingManager.isPro.collectAsState()
    // Dismiss the paywall the instant entitlement turns on (purchase or restore).
    LaunchedEffect(isPro) { if (isPro) onClose() }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .noRippleClickable(onClose),
        contentAlignment = Alignment.Center,
    ) {
        // Inner card; absorb taps so they don't fall through to the dismiss scrim.
        Column(
            Modifier
                .padding(24.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Temper.colors.card)
                .border(1.dp, Temper.colors.border, RoundedCornerShape(16.dp))
                .noRippleClickable { }
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.fillMaxWidth()) {
                Icon(
                    Icons.Filled.Close, "Close", tint = Temper.colors.earth,
                    modifier = Modifier.align(Alignment.TopEnd).size(22.dp).noRippleClickable(onClose),
                )
                Icon(
                    Icons.Filled.AutoAwesome, null, tint = Temper.colors.orange,
                    modifier = Modifier.align(Alignment.Center).size(36.dp),
                )
            }

            Text("Temper Pro", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown)
            Text(
                "Instantly identify chocolate bars from a photo using AI.",
                fontSize = 15.sp, color = Temper.colors.earth, textAlign = TextAlign.Center,
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(price ?: "Monthly subscription", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Temper.colors.brown)
                Text("Auto-renewing subscription · Cancel anytime", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.earth)
            }

            // Subscribe — launches the Play purchase flow.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(Temper.colors.orange, Temper.colors.orangeLight)))
                    .noRippleClickable { activity?.let { BillingManager.purchase(it) } }
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (purchasing) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text("Subscribe", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            purchaseError?.let {
                Text(it, fontSize = 12.sp, color = Temper.colors.danger, textAlign = TextAlign.Center)
            }

            onSkip?.let {
                Text("Continue without AI", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Temper.colors.earth, modifier = Modifier.noRippleClickable(it))
            }
            Text(
                "Restore Purchase",
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green,
                modifier = Modifier.noRippleClickable { BillingManager.restore() },
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "The subscription renews automatically each period unless cancelled. Manage or cancel in Google Play.",
                    fontSize = 11.sp, color = Temper.colors.earth.copy(alpha = 0.8f), textAlign = TextAlign.Center,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Terms of Use", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green, modifier = Modifier.noRippleClickable { openUrl(TERMS_URL) })
                    Text("·", color = Temper.colors.earth.copy(alpha = 0.5f))
                    Text("Privacy Policy", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.green, modifier = Modifier.noRippleClickable { openUrl(PRIVACY_URL) })
                }
            }
        }
    }
}

package com.dianahilton.temper.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.temperGreenGradient

/**
 * The app's primary call-to-action: a full-width green-gradient pill with white
 * bold text (16pt corner radius, 17pt label) — the green button used across the
 * iOS views (AuthView "Continue", primary form actions, etc.). When [enabled] is
 * false it dims to 50% and stops accepting taps, mirroring iOS's `.opacity(0.5)`
 * disabled treatment.
 */
@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clip(RoundedCornerShape(Temper.radii.large))
            .background(temperGreenGradient())
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 17.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Temper.type.button, color = Color.White)
    }
}

package com.dianahilton.temper.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// The iOS app uses the system font (San Francisco) everywhere via
// `.font(.system(size:weight:))` — no bundled custom font. The faithful Android
// analogue is the platform system font (Roboto), so we use FontFamily.Default.
//
// SwiftUI → Compose weight mapping:
//   .medium (500) → Medium ; .semibold (600) → SemiBold ;
//   .bold (700)   → Bold   ; .heavy (800)    → ExtraBold
private val Sys = FontFamily.Default

/**
 * Named text styles capturing the recurring size/weight pairs from the iOS
 * source. Color is intentionally left unset — iOS applies color separately via
 * `.foregroundColor(...)`, so call sites set it with `color = Temper.colors.*`.
 * Exposed through [Temper.type].
 */
object TemperType {
    // Display / titles
    val splash = TextStyle(fontFamily = Sys, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp)
    val screenTitle = TextStyle(fontFamily = Sys, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)

    // Big numerics (ratings)
    val ratingHuge = TextStyle(fontFamily = Sys, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp)
    val ratingLarge = TextStyle(fontFamily = Sys, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)

    // Content
    val cardTitle = TextStyle(fontFamily = Sys, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    val value = TextStyle(fontFamily = Sys, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    val button = TextStyle(fontFamily = Sys, fontWeight = FontWeight.Bold, fontSize = 17.sp)

    val body = TextStyle(fontFamily = Sys, fontWeight = FontWeight.Normal, fontSize = 14.sp)
    val bodyMedium = TextStyle(fontFamily = Sys, fontWeight = FontWeight.Medium, fontSize = 14.sp)
    val bodySemibold = TextStyle(fontFamily = Sys, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    val caption = TextStyle(fontFamily = Sys, fontWeight = FontWeight.Normal, fontSize = 13.sp)

    // Labels
    val label = TextStyle(fontFamily = Sys, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    val sectionLabel = TextStyle(fontFamily = Sys, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
    val tag = TextStyle(fontFamily = Sys, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
    val tabLabel = TextStyle(fontFamily = Sys, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
    // SpecCell label / bar-card brand: 10pt semibold, tracking 0.5.
    val microLabel = TextStyle(fontFamily = Sys, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, letterSpacing = 0.5.sp)
    val badge = TextStyle(fontFamily = Sys, fontWeight = FontWeight.Bold, fontSize = 9.sp)
}

// Material typography slots, so default Material text components inherit the
// system font and roughly iOS-sized text rather than the M3 defaults.
val TemperTypography = Typography(
    titleLarge = TemperType.screenTitle,
    titleMedium = TemperType.cardTitle,
    bodyLarge = TemperType.body.copy(fontSize = 16.sp),
    bodyMedium = TemperType.body,
    bodySmall = TemperType.caption,
    labelLarge = TemperType.button,
    labelMedium = TemperType.label,
    labelSmall = TemperType.tag,
)

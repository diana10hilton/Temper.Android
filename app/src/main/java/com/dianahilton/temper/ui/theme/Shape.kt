package com.dianahilton.temper.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// Corner radii used across the iOS source. Each value is taken directly from a
// `RoundedRectangle(cornerRadius:)` / `clipShape` call in the SwiftUI views.
object TemperRadii {
    val badge = 5.dp        // type badge on bar cards
    val chip = 8.dp         // dropdown selected tags
    val small = 10.dp       // inline tags, small inputs, date pickers
    val card = 12.dp        // canonical cardStyle(), spec cells, thumbnails
    val medium = 14.dp      // search bar, type tiles, scoring cards, share button
    val large = 16.dp       // bar cards, primary action buttons
    val xl = 20.dp          // shareable tasting card
}

// Spacing / stroke tokens recurring in the iOS layout.
object TemperDimens {
    val hairline = 1.dp         // standard 1pt border stroke
    val cardPadding = 14.dp     // cardStyle() inset
    val screenPadding = 20.dp   // common horizontal screen inset
    val sectionSpacing = 24.dp  // gap between form/content sections
}

// Material shape slots mapped onto the Temper radii so any Material component
// we do use picks up iOS-matching corners instead of the M3 defaults.
val TemperShapes = Shapes(
    extraSmall = RoundedCornerShape(TemperRadii.small),
    small = RoundedCornerShape(TemperRadii.card),
    medium = RoundedCornerShape(TemperRadii.medium),
    large = RoundedCornerShape(TemperRadii.large),
    extraLarge = RoundedCornerShape(TemperRadii.xl),
)

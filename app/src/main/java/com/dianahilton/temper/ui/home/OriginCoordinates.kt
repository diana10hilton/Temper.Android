package com.dianahilton.temper.ui.home

import com.google.android.gms.maps.model.LatLng

/**
 * Approximate country-center coordinates for each cacao origin, ported verbatim
 * from iOS `MapSection.swift`'s `originCoordinates` dictionary. Keys are the exact
 * flag-prefixed origin strings stored on a [com.dianahilton.temper.data.model.ChocolateBar]
 * (e.g. "🇻🇪 Venezuela"), so [OriginsMapSection] can look a pin up by `origin`
 * directly. Any origin not in this table simply gets no map pin (matching iOS,
 * which drops unknown origins from the map).
 */
val originCoordinates: Map<String, LatLng> = mapOf(
    "🇻🇪 Venezuela" to LatLng(8.0, -66.0),
    "🇳🇮 Nicaragua" to LatLng(12.8, -85.2),
    "🇵🇪 Peru" to LatLng(-9.2, -75.0),
    "🇲🇬 Madagascar" to LatLng(-18.8, 47.5),
    "🇪🇨 Ecuador" to LatLng(-1.8, -78.2),
    "🇬🇭 Ghana" to LatLng(7.9, -1.0),
    "🇧🇷 Brazil" to LatLng(-10.0, -55.0),
    "🇧🇴 Bolivia" to LatLng(-16.3, -63.6),
    "🇨🇴 Colombia" to LatLng(4.0, -74.0),
    "🇩🇴 Dominican Republic" to LatLng(18.7, -70.2),
    "🇵🇬 Papua New Guinea" to LatLng(-6.3, 143.9),
    "🇫🇯 Fiji" to LatLng(-17.7, 178.1),
    "🇹🇿 Tanzania" to LatLng(-6.4, 34.9),
    "🇮🇩 Indonesia" to LatLng(-2.5, 118.0),
    "🇵🇭 Philippines" to LatLng(12.9, 121.8),
    "🇻🇳 Vietnam" to LatLng(14.1, 108.3),
    "🇨🇮 Ivory Coast" to LatLng(7.5, -5.5),
    "🇲🇽 Mexico" to LatLng(23.6, -102.6),
    "🇯🇲 Jamaica" to LatLng(18.1, -77.3),
    "🇸🇧 Solomon Islands" to LatLng(-9.6, 160.2),
)

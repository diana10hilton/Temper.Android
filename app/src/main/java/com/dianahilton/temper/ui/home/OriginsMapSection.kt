package com.dianahilton.temper.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.dianahilton.temper.data.model.ProfileFilter
import com.dianahilton.temper.ui.components.SectionLabel
import com.dianahilton.temper.ui.theme.Temper
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState

/**
 * "Origins You've Tasted", ported from iOS `OriginsMapSection` (MapSection.swift).
 * iOS renders an interactive MapKit world map with a tappable pin per origin
 * country; this is the Android equivalent built on Google Maps Compose. Each
 * origin in [HomeStats.uniqueOrigins] that has known coordinates (see
 * [originCoordinates]) gets a [Marker]: green normally, orange when it's the
 * active filter, echoing the iOS pin's green/orange selection states. Tapping a
 * pin toggles a [ProfileFilter.Origin] drill-down. Selection is derived straight
 * from [activeFilter], so clearing the filter elsewhere (e.g. the inline "clear"
 * button) resets the pin colour automatically — matching iOS's `onChange` reset.
 *
 * The map needs a Maps SDK key (see build.gradle.kts `MAPS_API_KEY`); without one
 * the tiles render blank but the app still builds and runs.
 */
@Composable
fun OriginsMapSection(
    stats: HomeStats,
    activeFilter: ProfileFilter,
    onFilterChange: (ProfileFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val origins = stats.uniqueOrigins
    Column(
        modifier
            .fillMaxWidth()
            .background(Temper.colors.pageBg)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Origins You've Tasted")
            Spacer(Modifier.weight(1f))
            val c = origins.size
            Text(
                if (c == 0) "No origins yet" else "$c countr${if (c == 1) "y" else "ies"}",
                style = Temper.type.label,
                color = Temper.colors.earth,
            )
        }

        if (origins.isEmpty()) {
            Text(
                "Log a bar with an origin to see it here.",
                style = Temper.type.caption,
                color = Temper.colors.earth,
            )
        } else {
            // Center on (5, 20) at a near-whole-world zoom, mirroring the iOS
            // camera (center lat 5 / long 20, ~130°×180° span).
            val cameraPositionState = rememberCameraPositionState {
                position = CameraPosition.fromLatLngZoom(LatLng(5.0, 20.0), 1f)
            }
            val shape = RoundedCornerShape(16.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clip(shape)
                    .border(Temper.dimens.hairline, Temper.colors.border, shape),
            ) {
                GoogleMap(
                    modifier = Modifier.matchParentSize(),
                    cameraPositionState = cameraPositionState,
                    // iOS draws custom +/- buttons; Google Maps' built-in zoom
                    // controls cover the same affordance.
                    uiSettings = MapUiSettings(zoomControlsEnabled = true),
                ) {
                    origins.forEach { origin ->
                        val coord = originCoordinates[origin] ?: return@forEach
                        val selected = activeFilter is ProfileFilter.Origin &&
                            activeFilter.origin == origin
                        key(origin) {
                            Marker(
                                state = rememberUpdatedMarkerState(position = coord),
                                icon = BitmapDescriptorFactory.defaultMarker(
                                    if (selected) {
                                        BitmapDescriptorFactory.HUE_ORANGE
                                    } else {
                                        BitmapDescriptorFactory.HUE_GREEN
                                    },
                                ),
                                title = origin,
                                onClick = {
                                    onFilterChange(
                                        if (selected) {
                                            ProfileFilter.None
                                        } else {
                                            ProfileFilter.Origin(origin)
                                        },
                                    )
                                    true
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

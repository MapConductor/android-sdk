package com.mapconductor.example.pages.pmtiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mapconductor.core.features.GeoPoint
import com.mapconductor.core.map.MapCameraPosition
import com.mapconductor.core.map.MapViewStateInterface
import com.mapconductor.core.map.VectorStyleSupportKey
import com.mapconductor.example.MapViewContainer
import com.mapconductor.example.pages.vectortile.showProviderBasemap
import com.mapconductor.example.ui.DefaultMapViewItems
import com.mapconductor.example.ui.DemoMapPageScaffold
import com.mapconductor.pmtiles.PMTilesRasterLayer
import com.mapconductor.vectortile.VectorTileLayer

/**
 * Reads PMTiles archives straight from a server, on whichever map is chosen.
 *
 * "Vector" draws a Protomaps basemap of Florence through `VectorTileLayer`,
 * whose style names the archive with a `pmtiles://` URL. "Raster" shows USGS
 * imagery of Mount Whitney through `PMTilesRasterLayer`. Both read only the
 * ranges of the archive that the visible tiles need.
 */
@Composable
fun PMTilesPage(
    modifier: Modifier = Modifier,
    onToggleSidebar: () -> Unit = {},
) {
    var mode by remember { mutableStateOf(Mode.VECTOR) }
    var mapViewState by remember { mutableStateOf<MapViewStateInterface<*>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val initCameraPosition = remember { Mode.VECTOR.camera }

    // The archives cover a city and a mountain; going to each is part of
    // switching to it.
    LaunchedEffect(mode, mapViewState) {
        message = null
        val state = mapViewState ?: return@LaunchedEffect
        state.moveCameraTo(mode.camera, durationMillis = 0)
        // The Florence archive is a whole basemap, so the map's own is put
        // away for it -- on the maps that draw a style themselves the archive
        // becomes their basemap; elsewhere it is drawn on top of a blank map.
        // The imagery covers one mountain, and sits on the map's basemap.
        if (!state.serviceRegistry.has(VectorStyleSupportKey)) {
            showProviderBasemap(state, visible = mode == Mode.RASTER)
        }
    }

    DemoMapPageScaffold(
        menuItems = DefaultMapViewItems(initCameraPosition),
        onToggleSidebar = onToggleSidebar,
        onMapViewStateChanged = { mapViewState = it },
    ) { paddings ->
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .padding(paddings),
            contentAlignment = Alignment.Center,
        ) {
            mapViewState?.let { state ->
                MapViewContainer(state = state) {
                    when (mode) {
                        Mode.VECTOR ->
                            VectorTileLayer(
                                styleJson = PMTilesSamples.vectorStyle,
                                asBasemap = true,
                                onDiagnostics = { list ->
                                    list.firstOrNull { it.contains("PMTiles") }?.let { message = it }
                                },
                            )
                        Mode.RASTER ->
                            PMTilesRasterLayer(
                                url = PMTilesSamples.RASTER_URL,
                                attribution = "USGS",
                                onError = { message = "the archive could not be opened: ${it.message}" },
                            )
                    }
                }
            }

            Card(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 28.dp),
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Mode.entries.forEach { entry ->
                            FilterChip(
                                selected = mode == entry,
                                onClick = { mode = entry },
                                label = { Text(entry.label, fontSize = 12.sp) },
                                modifier = Modifier.testTag("pmtiles-${entry.name.lowercase()}"),
                            )
                        }
                    }
                    Text(mode.caption, fontSize = 11.sp, color = Color(0xFF475569))
                    message?.let { Text(it, fontSize = 11.sp, color = Color(0xFFB91C1C)) }
                }
            }
        }
    }
}

private enum class Mode(
    val label: String,
    val caption: String,
    val camera: MapCameraPosition,
) {
    VECTOR(
        label = "Vector (Florence)",
        caption = "MVT drawn on the device from a pmtiles:// source",
        camera = camera(43.7696, 11.2558, 14.0),
    ),
    RASTER(
        label = "Raster (Mt. Whitney)",
        caption = "WebP tiles served as they are stored",
        camera = camera(36.5785, -118.2923, 13.0),
    ),
}

private fun camera(
    latitude: Double,
    longitude: Double,
    zoom: Double,
) = MapCameraPosition(
    position = GeoPoint.fromLatLong(latitude = latitude, longitude = longitude),
    zoom = zoom,
    bearing = 0.0,
    tilt = 0.0,
    paddings = null,
)

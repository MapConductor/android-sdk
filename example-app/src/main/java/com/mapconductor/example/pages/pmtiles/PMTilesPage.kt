package com.mapconductor.example.pages.pmtiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mapconductor.compose.marker.Marker
import com.mapconductor.compose.polygon.Polygon
import com.mapconductor.core.features.GeoPoint
import com.mapconductor.core.map.MapCameraPosition
import com.mapconductor.core.map.MapViewStateInterface
import com.mapconductor.core.map.VectorStyleSupportKey
import com.mapconductor.core.marker.ColorDefaultIcon
import com.mapconductor.core.marker.MarkerState
import com.mapconductor.core.polygon.PolygonState
import com.mapconductor.example.MapViewContainer
import com.mapconductor.example.pages.offlinemap.maskRing
import com.mapconductor.example.pages.offlinemap.rectangle
import com.mapconductor.example.pages.vectortile.showProviderBasemap
import com.mapconductor.example.ui.DefaultMapViewItems
import com.mapconductor.example.ui.DemoMapPageScaffold
import com.mapconductor.pmtiles.PMTilesExtract
import com.mapconductor.pmtiles.PMTilesRasterLayer
import com.mapconductor.pmtiles.PMTilesWriter
import com.mapconductor.vectortile.OfflinePackage
import com.mapconductor.vectortile.OfflinePackageDownloader
import com.mapconductor.vectortile.VectorTileLayer
import kotlin.math.pow
import kotlinx.coroutines.launch

/**
 * Reads PMTiles archives straight from a server, on whichever map is chosen.
 *
 * "Vector" draws a Protomaps basemap of Florence through `VectorTileLayer`,
 * whose style names the archive with a `pmtiles://` URL. "Raster" shows USGS
 * imagery of Mount Whitney through `PMTilesRasterLayer`. Both read only the
 * ranges of the archive that the visible tiles need.
 *
 * "Select area…" puts two draggable markers on the map, as the offline
 * page does: they are the south-west and north-east corners of the area to
 * keep, and the rest of the map is shaded. "Download" then keeps that area
 * on the device: for the vector archive an offline package (tiles, glyphs
 * and sprite), for the raster one a small PMTiles archive cut out of the
 * remote one. With "Airplane mode" on, only what was downloaded is drawn.
 */
@Composable
fun PMTilesPage(
    modifier: Modifier = Modifier,
    onToggleSidebar: () -> Unit = {},
) {
    var mode by remember { mutableStateOf(Mode.VECTOR) }
    var mapViewState by remember { mutableStateOf<MapViewStateInterface<*>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val packageDir = remember { context.filesDir.resolve("pmtiles-offline-florence") }
    val rasterFile = remember { context.filesDir.resolve("pmtiles-offline-whitney.pmtiles") }
    var offlinePackage by remember { mutableStateOf(OfflinePackage.open(packageDir)) }
    var rasterOffline by remember { mutableStateOf(rasterFile.takeIf { it.isFile }) }
    var airplane by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<String?>(null) }

    // The area to download: shown only while it is being chosen.
    var selecting by remember { mutableStateOf(false) }
    var southWest by remember { mutableStateOf(GeoPoint(43.7550, 11.2350)) }
    var northEast by remember { mutableStateOf(GeoPoint(43.7840, 11.2770)) }
    val mask =
        remember {
            PolygonState(
                id = "pmtiles-mask",
                points = maskRing(southWest, northEast),
                holes = listOf(rectangle(southWest, northEast)),
                fillColor = Color(0x80000000),
                strokeColor = Color.Transparent,
                strokeWidth = 0.dp,
                clickable = false,
                zIndex = 10_000,
            )
        }

    fun cornerMoved(dragged: MarkerState) {
        val point = GeoPoint.from(dragged.position)
        if (dragged.id == "pmtiles-sw") southWest = point else northEast = point
        mask.points = maskRing(southWest, northEast)
        mask.holes = listOf(rectangle(southWest, northEast))
    }
    val swMarker = remember { corner("pmtiles-sw", "SW", Color(0xFF1D4ED8), southWest, ::cornerMoved) }
    val neMarker = remember { corner("pmtiles-ne", "NE", Color(0xFFB91C1C), northEast, ::cornerMoved) }

    /**
     * Shows the corners around the middle of the map as it is now, about
     * half the screen apart at whatever zoom the map is at.
     */
    fun beginSelection() {
        val camera = mapViewState?.cameraPosition ?: mode.camera
        val center = camera.position
        val scale = 2.0.pow(13.0 - camera.zoom)
        southWest = GeoPoint(center.latitude - 0.0155 * scale, center.longitude - 0.0225 * scale)
        northEast = GeoPoint(center.latitude + 0.0155 * scale, center.longitude + 0.0225 * scale)
        swMarker.position = southWest
        neMarker.position = northEast
        mask.points = maskRing(southWest, northEast)
        mask.holes = listOf(rectangle(southWest, northEast))
        selecting = true
    }

    /** Keeps the chosen area of the archive on screen. */
    fun download() {
        val south = minOf(southWest.latitude, northEast.latitude)
        val north = maxOf(southWest.latitude, northEast.latitude)
        val west = minOf(southWest.longitude, northEast.longitude)
        val east = maxOf(southWest.longitude, northEast.longitude)
        scope.launch {
            message = null
            runCatching {
                when (mode) {
                    Mode.VECTOR -> {
                        offlinePackage = null
                        offlinePackage =
                            OfflinePackageDownloader.download(
                                styleJson = PMTilesSamples.vectorStyle,
                                bounds = OfflinePackage.Bounds(south = south, west = west, north = north, east = east),
                                minZoom = 0,
                                maxZoom = 15,
                                directory = packageDir,
                                onProgress = { progress = "${it.phase} ${it.done}/${it.total}" },
                            )
                    }
                    Mode.RASTER -> {
                        rasterOffline = null
                        PMTilesExtract.extract(
                            source = PMTilesSamples.RASTER_URL,
                            area = PMTilesWriter.Bounds(west = west, south = south, east = east, north = north),
                            minZoom = 8,
                            maxZoom = 15,
                            output = rasterFile,
                            onProgress = { progress = "tiles ${it.done}/${it.total}" },
                        )
                        rasterOffline = rasterFile
                    }
                }
            }.onSuccess { selecting = false }
                .onFailure { message = "download failed: ${it.message}" }
            progress = null
        }
    }

    fun clear() {
        when (mode) {
            Mode.VECTOR -> {
                OfflinePackage.delete(packageDir)
                offlinePackage = null
            }
            Mode.RASTER -> {
                rasterFile.delete()
                rasterOffline = null
            }
        }
    }

    val initCameraPosition = remember { Mode.VECTOR.camera }

    // The archives cover a city and a mountain; going to each is part of
    // switching to it.
    LaunchedEffect(mode, mapViewState) {
        message = null
        selecting = false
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
                    .fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            mapViewState?.let { state ->
                MapViewContainer(state = state) {
                    when (mode) {
                        // Keyed on the mode so flipping it rebuilds the layer
                        // and nothing lingers from a cache.
                        Mode.VECTOR ->
                            key(airplane, offlinePackage) {
                                VectorTileLayer(
                                    // A package carries the style it was made
                                    // from, with the archive's range written in.
                                    styleJson = offlinePackage?.styleJson ?: PMTilesSamples.vectorStyle,
                                    asBasemap = true,
                                    offlinePackage = offlinePackage,
                                    online = !airplane,
                                    onDiagnostics = { list ->
                                        list.firstOrNull { it.contains("PMTiles") }?.let { message = it }
                                    },
                                )
                            }
                        Mode.RASTER -> {
                            // The cut-out archive when there is one; offline
                            // without one there is nothing to show.
                            val url = rasterOffline?.path ?: PMTilesSamples.RASTER_URL.takeIf { !airplane }
                            if (url != null) {
                                key(url) {
                                    PMTilesRasterLayer(
                                        url = url,
                                        attribution = "USGS",
                                        onError = { message = "the archive could not be opened: ${it.message}" },
                                    )
                                }
                            }
                        }
                    }
                    if (selecting) {
                        Polygon(mask)
                        Marker(swMarker)
                        Marker(neMarker)
                    }
                }
            }

            Card(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(paddings)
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
                    val hasDownload = if (mode == Mode.VECTOR) offlinePackage != null else rasterOffline != null
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selecting) {
                            Button(
                                onClick = ::download,
                                enabled = progress == null && !airplane,
                                modifier = Modifier.testTag("pmtiles-download"),
                            ) {
                                Text(if (progress == null) "Download" else "Downloading…", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { selecting = false },
                                enabled = progress == null,
                                modifier = Modifier.testTag("pmtiles-cancel"),
                            ) { Text("Cancel", fontSize = 12.sp) }
                        } else {
                            Button(
                                onClick = ::beginSelection,
                                enabled = !airplane,
                                modifier = Modifier.testTag("pmtiles-select"),
                            ) { Text("Select area…", fontSize = 12.sp) }
                            FilterChip(
                                selected = airplane,
                                onClick = { airplane = !airplane },
                                label = {
                                    Text(
                                        if (airplane) "✈ Airplane mode ON" else "✈ Airplane mode",
                                        fontSize = 12.sp,
                                    )
                                },
                                modifier = Modifier.testTag("pmtiles-airplane"),
                            )
                            OutlinedButton(
                                onClick = ::clear,
                                enabled = progress == null && hasDownload,
                            ) { Text("Clear", fontSize = 12.sp) }
                        }
                    }
                    Text(mode.caption, fontSize = 11.sp, color = Color(0xFF475569))
                    val kept =
                        when (mode) {
                            Mode.VECTOR ->
                                offlinePackage?.manifest?.let { "on device: ${it.tiles} tiles, ${it.bytes / 1024} KB" }
                            Mode.RASTER -> rasterOffline?.let { "on device: ${it.length() / 1024} KB" }
                        }
                    val status =
                        progress
                            ?: "drag SW/NE to choose the area, then Download".takeIf { selecting }
                            ?: kept
                            ?: "nothing downloaded: Select area…, then Download"
                    Text(status, fontSize = 11.sp, color = Color(0xFF475569))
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

/** A draggable corner of the area to download. */
private fun corner(
    id: String,
    label: String,
    color: Color,
    position: GeoPoint,
    onMoved: (MarkerState) -> Unit,
) = MarkerState(
    id = id,
    position = position,
    draggable = true,
    clickable = false,
    icon =
        ColorDefaultIcon(
            fillColor = color,
            strokeColor = Color.White,
            label = label,
            labelTextColor = Color.White,
        ),
    onDrag = onMoved,
    onDragEnd = onMoved,
)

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

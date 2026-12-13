package com.mapconductor.example.pages.geopackage

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mapconductor.core.features.GeoPoint
import com.mapconductor.core.map.MapCameraPosition
import com.mapconductor.core.map.MapViewStateInterface
import com.mapconductor.example.MapViewContainer
import com.mapconductor.example.ui.DefaultMapViewItems
import com.mapconductor.example.ui.DemoMapPageScaffold
import com.mapconductor.geopackage.GeoPackageRasterLayer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Aerial photographs of the area around Tokyo Station, 3 km square: 63
 * tiles at zooms 11-16 in a 2.4 MB GeoPackage, JPEG inside and PNG at the
 * edges, where the photo ends. Made with GDAL from GSI's seamless aerial
 * photo tiles, with an alpha band added (`gdalbuildvrt -addalpha`) so the
 * edges are transparent rather than black. react-sdk の examples/basic の `geopackage` ページと同じファイル。
 */
private const val ASSET = "geopackage/tokyo-station.gpkg"

private const val ATTRIBUTION = "地理院タイル"

private val CAMERA =
    MapCameraPosition(
        position = GeoPoint.fromLatLong(latitude = 35.6812, longitude = 139.7671),
        zoom = 15.0,
        bearing = 0.0,
        tilt = 0.0,
        paddings = null,
    )

/**
 * Shows the tile table of a GeoPackage on whichever map is chosen.
 *
 * The file ships with the app and is copied to the app's files on first use;
 * `GeoPackageRasterLayer` reads only the pages the visible tiles need, and
 * hands the tiles to the map through the local tile server. A remote file
 * (`https://…/x.gpkg`) is read the same way with HTTP Range requests.
 *
 * react-sdk の `GeoPackagePage` と同じ。
 */
@Composable
fun GeoPackagePage(
    modifier: Modifier = Modifier,
    onToggleSidebar: () -> Unit = {},
) {
    val context = LocalContext.current
    var mapViewState by remember { mutableStateOf<MapViewStateInterface<*>?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        file =
            withContext(Dispatchers.IO) {
                val target = context.filesDir.resolve(ASSET)
                if (!target.isFile) {
                    target.parentFile?.mkdirs()
                    context.assets.open(ASSET).use { input -> target.outputStream().use { input.copyTo(it) } }
                }
                target
            }
    }

    DemoMapPageScaffold(
        menuItems = DefaultMapViewItems(CAMERA),
        onToggleSidebar = onToggleSidebar,
        onMapViewStateChanged = { mapViewState = it },
    ) { paddings ->
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            mapViewState?.let { state ->
                MapViewContainer(state = state) {
                    file?.let { gpkg ->
                        GeoPackageRasterLayer(
                            url = gpkg.path,
                            opacity = opacity,
                            attribution = ATTRIBUTION,
                            onError = { message = "the GeoPackage could not be shown: ${it.message}" },
                        )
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
                    Text("Opacity: %.2f".format(opacity), fontSize = 12.sp)
                    Slider(
                        value = opacity,
                        onValueChange = { opacity = it },
                        valueRange = 0f..1f,
                        modifier = Modifier.testTag("geopackage-opacity"),
                    )
                    Text(
                        "Tiles read from a .gpkg on the device, a page at a time",
                        fontSize = 11.sp,
                        color = Color(0xFF475569),
                    )
                    message?.let { Text(it, fontSize = 11.sp, color = Color(0xFFB91C1C)) }
                }
            }
        }
    }
}

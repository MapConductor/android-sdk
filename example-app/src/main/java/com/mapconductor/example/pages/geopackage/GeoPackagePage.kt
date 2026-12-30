package com.mapconductor.example.pages.geopackage

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import com.mapconductor.compose.info.InfoBubble
import com.mapconductor.core.features.GeoPoint
import com.mapconductor.core.map.MapCameraPosition
import com.mapconductor.core.map.MapViewStateInterface
import com.mapconductor.example.MapViewContainer
import com.mapconductor.example.ui.DefaultMapViewItems
import com.mapconductor.example.ui.DemoMapPageScaffold
import com.mapconductor.geopackage.GeoPackage
import com.mapconductor.geopackage.GeoPackageContent
import com.mapconductor.geopackage.GeoPackageRasterLayer
import com.mapconductor.vectortile.VectorTileFeature
import com.mapconductor.vectortile.VectorTileLayer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The area around Tokyo Station in one 4.2 MB GeoPackage, two kinds of
 * layer side by side in `gpkg_contents`:
 *
 * - `tokyo_station`, tiles: aerial photographs, 3 km square, zooms 11-16.
 *   GSI's seamless aerial photo tiles through GDAL, with an alpha band
 *   (`gdalbuildvrt -addalpha`) so the edges are transparent rather than
 *   black, `TILING_SCHEME=GoogleMapsCompatible`, `TILE_FORMAT=AUTO`.
 * - `building`, `road`, `railway`, `waterarea`, `label`, features in
 *   EPSG:4326, 1.5 km square: GSI's experimental vector tiles at z16 through
 *   `ogr2ogr`, each with the R-tree GDAL writes.
 *
 * react-sdk の examples/basic の `geopackage` ページと同じファイル。
 */
private const val ASSET = "geopackage/tokyo-station.gpkg"

/**
 * Where the asset is copied to. Named after the asset's size, so a new file
 * in a new build is copied again rather than the old copy read.
 */
private const val COPY = "geopackage/tokyo-station-4177920.gpkg"

private const val ATTRIBUTION = "地理院タイル"

private const val GSI_VECTOR_ATTRIBUTION =
    "<a href=\"https://github.com/gsi-cyberjapan/experimental_bvmap\">国土地理院ベクトルタイル提供実験</a>"

private val CAMERA =
    MapCameraPosition(
        position = GeoPoint.fromLatLong(latitude = 35.6812, longitude = 139.7671),
        zoom = 15.0,
        bearing = 0.0,
        tilt = 0.0,
        paddings = null,
    )

/** How each of the sample's feature tables is drawn; any other table gets [genericLayers]. */
private val TABLE_LAYERS: Map<String, List<String>> =
    mapOf(
        "waterarea" to listOf("""{"type":"fill","paint":{"fill-color":"#4aa3df","fill-opacity":0.6}}"""),
        "building" to
            listOf(
                """{"type":"fill","paint":{"fill-color":"#f59e0b","fill-opacity":0.45}}""",
                """{"type":"line","paint":{"line-color":"#b45309","line-width":0.8}}""",
            ),
        "road" to
            listOf(
                """{"type":"line","layout":{"line-cap":"round","line-join":"round"},
                  "paint":{"line-color":"#ffffff",
                  "line-width":["interpolate",["linear"],["zoom"],14,0.8,18,["+",2,["coalesce",["get","rnkWidth"],0]]]}}""",
            ),
        "railway" to
            listOf(
                """{"type":"line","paint":{"line-color":"#1f2937","line-width":2}}""",
                """{"type":"line","paint":{"line-color":"#ffffff","line-width":1,"line-dasharray":[4,4]}}""",
            ),
        // Drawn into the tiles, so between zoom levels it is scaled with
        // them (down to 0.71x): sized to stay readable there.
        "label" to
            listOf(
                """{"type":"symbol","minzoom":15,
                  "layout":{"text-field":["get","knj"],"text-font":["NotoSansJP-Regular"],"text-size":16},
                  "paint":{"text-color":"#111827","text-halo-color":"#ffffff","text-halo-width":2}}""",
            ),
    )

private fun genericLayers(): List<String> =
    listOf(
        """{"type":"fill","filter":["==","${'$'}type","Polygon"],"paint":{"fill-color":"#8b5cf6","fill-opacity":0.4}}""",
        """{"type":"line","filter":["==","${'$'}type","LineString"],"paint":{"line-color":"#8b5cf6","line-width":2}}""",
        """{"type":"circle","filter":["==","${'$'}type","Point"],"paint":{"circle-color":"#8b5cf6","circle-radius":4}}""",
    )

/** A style drawing [tables] of the GeoPackage at [path], a source layer each. */
private fun featureStyle(
    path: String,
    tables: List<String>,
): String {
    val layers = JSONArray()
    for (table in tables) {
        (TABLE_LAYERS[table] ?: genericLayers()).forEachIndexed { i, layer ->
            layers.put(
                JSONObject(layer)
                    .put("id", "$table-$i")
                    .put("source", "gpkg")
                    .put("source-layer", table),
            )
        }
    }
    return JSONObject()
        .put("version", 8)
        .put("glyphs", "https://gsi-cyberjapan.github.io/optimal_bvmap/glyphs/{fontstack}/{range}.pbf")
        .put(
            "sources",
            JSONObject().put(
                "gpkg",
                JSONObject()
                    .put("type", "vector")
                    .put("url", "geopackage://$path")
                    .put("attribution", GSI_VECTOR_ATTRIBUTION),
            ),
        ).put("layers", layers)
        .toString()
}

/** A name-like property of a clicked feature: a label's text, else its feature code. */
private fun featureName(feature: VectorTileFeature): String? =
    listOf("name", "knj", "ftCode")
        .firstNotNullOfOrNull { key -> feature.properties[key]?.let { "$key: $it" } }

/**
 * Shows every layer of a GeoPackage on whichever map is chosen: its tile
 * table with `GeoPackageRasterLayer`, its feature tables with
 * `VectorTileLayer` and a `geopackage://` source.
 *
 * The file ships with the app and is copied to the app's files on first use.
 * Only the pages the visible tiles need are read: tiles by their key,
 * features through each table's R-tree. A remote file (`https://…/x.gpkg`)
 * is read the same way with HTTP Range requests.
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
    var contents by remember { mutableStateOf<List<GeoPackageContent>>(emptyList()) }
    var featureTableNames by remember { mutableStateOf<Set<String>>(emptySet()) }
    var hidden by remember { mutableStateOf<Set<String>>(emptySet()) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var message by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<Pair<VectorTileFeature, GeoPoint>?>(null) }

    LaunchedEffect(Unit) {
        val copied =
            withContext(Dispatchers.IO) {
                val target = context.filesDir.resolve(COPY)
                if (!target.isFile) {
                    target.parentFile?.mkdirs()
                    val partial = File(target.path + ".part")
                    context.assets.open(ASSET).use { input -> partial.outputStream().use { input.copyTo(it) } }
                    partial.renameTo(target)
                }
                target
            }
        // What the file holds, from gpkg_contents: a few pages at the start of the file.
        runCatching {
            withContext(Dispatchers.IO) {
                GeoPackage.open(copied.path).use { gp ->
                    gp.contents() to
                        gp.featureTables().map { it.tableName }.toSet()
                }
            }
        }.onSuccess { (all, features) ->
            contents = all
            featureTableNames = features
        }.onFailure { message = "the GeoPackage could not be opened: ${it.message}" }
        file = copied
    }

    val tileTable = contents.firstOrNull { it.dataType == "tiles" }
    val shownFeatures = contents.map { it.tableName }.filter { it in featureTableNames && it !in hidden }
    val style = remember(file, shownFeatures) { file?.let { featureStyle(it.path, shownFeatures) } }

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
                // A click on nothing closes the bubble; the layer's onClick
                // comes after this, so a click on a feature opens it again.
                MapViewContainer(state = state, onMapClick = { picked = null }) {
                    val gpkg = file
                    // Kept mounted and hidden rather than removed, so showing
                    // it again reads nothing; the features stay above it by
                    // their zIndex.
                    if (gpkg != null && tileTable != null) {
                        GeoPackageRasterLayer(
                            url = gpkg.path,
                            table = tileTable.tableName,
                            opacity = opacity,
                            visible = tileTable.tableName !in hidden,
                            attribution = ATTRIBUTION,
                            onError = { message = "the tiles could not be shown: ${it.message}" },
                        )
                    }
                    if (style != null && shownFeatures.isNotEmpty()) {
                        VectorTileLayer(
                            style = style,
                            zIndex = 1,
                            onClick = { feature, position -> picked = feature to position },
                            onDiagnostics = { lines ->
                                lines.lastOrNull { it.contains("GeoPackage") || it.contains("could not") }?.let {
                                    message =
                                        it
                                }
                            },
                        )
                    }
                    picked?.let { (feature, position) ->
                        InfoBubble(position = position) {
                            Column(modifier = Modifier.testTag("geopackage-picked")) {
                                Text("${feature.sourceLayer} #${feature.id}", fontSize = 13.sp)
                                featureName(feature)?.let { Text(it, fontSize = 12.sp) }
                            }
                        }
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
                    Text("Aerial photo opacity: %.2f".format(opacity), fontSize = 12.sp)
                    Slider(
                        value = opacity,
                        onValueChange = { opacity = it },
                        valueRange = 0f..1f,
                        modifier = Modifier.testTag("geopackage-opacity"),
                    )
                    Text("Layers in gpkg_contents", fontSize = 11.sp, color = Color(0xFF475569))
                    for (content in contents) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = content.tableName !in hidden,
                                onCheckedChange = { checked ->
                                    hidden = if (checked) hidden - content.tableName else hidden + content.tableName
                                },
                                modifier = Modifier.testTag("geopackage-layer-${content.tableName}"),
                            )
                            Text("${content.tableName} (${content.dataType})", fontSize = 12.sp)
                        }
                    }
                    Text(
                        "One .gpkg read a page at a time: tiles as they are stored, features cut into vector tiles on the device",
                        fontSize = 11.sp,
                        color = Color(0xFF475569),
                    )
                    message?.let { Text(it, fontSize = 11.sp, color = Color(0xFFB91C1C)) }
                }
            }
        }
    }
}

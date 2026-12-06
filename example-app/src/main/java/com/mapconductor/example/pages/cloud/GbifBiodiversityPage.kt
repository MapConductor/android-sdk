package com.mapconductor.example.pages.cloud

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mapconductor.compose.info.InfoBubble
import com.mapconductor.core.features.GeoPoint
import com.mapconductor.core.map.MapCameraPosition
import com.mapconductor.core.map.MapViewStateInterface
import com.mapconductor.example.MapViewContainer
import com.mapconductor.example.ui.DefaultMapViewItems
import com.mapconductor.example.ui.DemoMapPageScaffold
import com.mapconductor.geojson.GeoJSONFeature
import com.mapconductor.geojson.GeoJSONLayer
import com.mapconductor.geojson.GeoJSONLayerState
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormatSymbols
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.ln
import kotlin.math.roundToInt
import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The proxy's policy allows geohash precision 2–7 for this source. */
private const val MIN_PRECISION = 2
private const val MAX_PRECISION = 7

/** All of Japan, asked for before the map reports what it shows. */
private val JAPAN: CloudQuery.BBox = listOf(122.0, 24.0, 154.0, 46.0)

private enum class Taxon(
    val gbif: String,
    val label: String,
) {
    Aves("Aves", "Birds"),
    Insecta("Insecta", "Insects"),
    Mammalia("Mammalia", "Mammals"),
}

private enum class Measure(
    val key: String,
    val label: String,
) {
    Records("records", "Records"),
    Species("species", "Species"),
}

private enum class Period(
    val label: String,
) {
    Year("One year"),
    Month("One month, 2010–"),
}

private class SpeciesRow(
    val name: String,
    val n: Int,
    val info: GbifTaxa.Taxon? = null,
)

private data class Selected(
    val position: GeoPoint,
    val cell: String,
    val value: Int,
    /** Null while the cell's species are being looked up. */
    val species: List<SpeciesRow>? = null,
)

/** Low to high; the count is spread on a log scale, since a few cells hold most records. */
private val RAMP =
    listOf(
        Triple(255, 255, 204),
        Triple(199, 233, 180),
        Triple(127, 205, 187),
        Triple(65, 182, 196),
        Triple(29, 145, 192),
        Triple(34, 94, 168),
        Triple(12, 44, 132),
    )

private fun colour(
    value: Int,
    max: Int,
): Int {
    val t = if (max <= 1) 1.0 else ln(value.toDouble()) / ln(max.toDouble())
    val index = (t * (RAMP.size - 1)).roundToInt().coerceIn(0, RAMP.size - 1)
    val (r, g, b) = RAMP[index]
    return android.graphics.Color.argb(190, r, g, b)
}

private fun value(
    feature: GeoJSONFeature,
    measure: Measure,
): Int = (feature.properties[measure.key] as? Number)?.toInt() ?: 0

/**
 * Where plants and animals have been recorded in Japan, from GBIF's occurrence
 * records in BigQuery, counted per geohash cell.
 *
 * The page never sees BigQuery: it asks a MapConductor query proxy for "birds,
 * 2024, counted per cell in this view", and the proxy answers from a
 * pre-aggregated table where it can. The same sample as iOS's and react's
 * "Biodiversity in Japan (GBIF)".
 */
@Composable
fun GbifBiodiversityPage(
    modifier: Modifier = Modifier,
    onToggleSidebar: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val camera = remember { MapCameraPosition(position = GeoPoint(36.5, 137.5), zoom = 5.0) }
    var mapState by remember { mutableStateOf<MapViewStateInterface<*>?>(null) }

    var bbox by remember { mutableStateOf(JAPAN) }
    var zoom by remember { mutableStateOf(5.0) }
    var taxon by remember { mutableStateOf(Taxon.Aves) }
    var measure by remember { mutableStateOf(Measure.Records) }
    var period by remember { mutableStateOf(Period.Year) }
    // What the slider shows; `year` and `month` follow it once it settles.
    var sliderValue by remember { mutableStateOf(2024f) }
    var year by remember { mutableStateOf(2024) }
    var month by remember { mutableStateOf(5) }
    var result by remember { mutableStateOf<CloudQuery.Result?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Selected?>(null) }
    val cache = remember { mutableStateMapOf<String, CloudQuery.Result>() }

    val precision = CloudQuery.geohashPrecision(zoom, MIN_PRECISION, MAX_PRECISION)
    val whereClause = whereClause(taxon, period, year, month)
    val requestBody =
        JSONObject()
            .put("source", "occurrences")
            .put("bbox", JSONArray(bbox))
            .put("where", whereClause)
            .put(
                "aggregate",
                JSONObject()
                    .put("groupBy", JSONArray().put(JSONArray().put("geohash").put(precision)))
                    .put(
                        "metrics",
                        JSONObject()
                            .put("records", JSONArray().put("count"))
                            .put("species", JSONArray().put("countDistinct").put("species")),
                    ),
            )
    // JSONObject keeps insertion order, which is fixed above, so the text is a stable key.
    val requestKey = requestBody.toString()

    // One request per view and setting; repeats come from the cache.
    LaunchedEffect(requestKey) {
        cache[requestKey]?.let {
            result = it
            error = null
            return@LaunchedEffect
        }
        // The camera and the slider both settle in steps; wait for the last.
        delay(250)
        loading = true
        try {
            val answer = CloudQuery.query(context, requestBody)
            cache[requestKey] = answer
            result = answer
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: e.toString()
        } finally {
            loading = false
        }
    }

    // The slider settles before the query follows it.
    LaunchedEffect(sliderValue) {
        delay(150)
        if (period == Period.Year) year = sliderValue.roundToInt() else month = sliderValue.roundToInt()
    }

    val maxValue = maxOf(1, result?.features?.maxOfOrNull { value(it, measure) } ?: 1)
    val cells =
        remember(result, measure) {
            result?.features?.map { feature ->
                feature.copy(
                    fillColor = colour(maxOf(1, value(feature, measure)), maxValue),
                    strokeColor = android.graphics.Color.argb(60, 0, 0, 0),
                    strokeWidth = 0.5f,
                )
            } ?: emptyList()
        }

    // Tapping a cell asks for its most-recorded species: a second query, on the raw table.
    val onCellClick by rememberUpdatedState { feature: GeoJSONFeature, position: GeoPoint ->
        val cell = feature.properties["cell"] as? String
        if (!cell.isNullOrEmpty()) {
            val start = Selected(position, cell, value(feature, measure))
            selected = start
            val cls = taxon.gbif
            val body = speciesQuery(cell, whereClause)
            scope.launch {
                fun update(rows: List<SpeciesRow>) {
                    if (selected?.cell == cell) selected = selected?.copy(species = rows)
                }
                try {
                    val rows =
                        CloudQuery.query(context, body).rows.map { row ->
                            SpeciesRow(row["species"] as? String ?: "?", (row["n"] as? Number)?.toInt() ?: 0)
                        }
                    update(rows)
                    // Plain names and pictures arrive a moment later from GBIF's species API.
                    update(describe(context, rows, cls))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    update(selected?.species ?: emptyList())
                }
            }
        }
    }
    val layerState = remember { GeoJSONLayerState(onClick = { feature, position -> onCellClick(feature, position) }) }

    DemoMapPageScaffold(
        menuItems = DefaultMapViewItems(camera),
        modifier = modifier,
        onToggleSidebar = onToggleSidebar,
        onMapViewStateChanged = { mapState = it },
    ) { padding ->
        mapState?.let { state ->
            MapViewContainer(
                state = state,
                onMapClick = { point ->
                    selected = null
                    layerState.processClick(point, pixelTolerance = 4.0, zoom = zoom)
                },
                onCameraMoveEnd = { position ->
                    zoom = position.zoom
                    position.visibleRegion?.bounds?.let { bounds ->
                        val sw = bounds.southWest
                        val ne = bounds.northEast
                        if (sw != null &&
                            ne != null
                        ) {
                            bbox = listOf(sw.longitude, sw.latitude, ne.longitude, ne.latitude)
                        }
                    }
                },
            ) {
                GeoJSONLayer(state = layerState, features = cells)
                selected?.let { cell ->
                    InfoBubble(
                        position = cell.position,
                        contentPadding = 10.dp,
                        cornerRadius = 6.dp,
                        tailSize = 10.dp,
                    ) {
                        SpeciesBubble(taxon, measure, cell)
                    }
                }
            }
        }

        if (loading) QueryingOverlay(Modifier.align(Alignment.Center))

        // Over the map, so that it never resizes the map.
        Card(
            Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = padding.calculateStartPadding(LayoutDirection.Ltr) + 16.dp,
                    end = 16.dp,
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ).widthIn(max = 360.dp),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Biodiversity in Japan (GBIF)", style = MaterialTheme.typography.titleMedium)
                if (CloudQuery.endpoint == null) {
                    Text(
                        "This page needs a MapConductor query proxy. Set MC_CLOUD_ENDPOINT in secrets.properties.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Red,
                    )
                }
                Segmented(Taxon.entries, taxon, { it.label }, Modifier.testTag("gbif-taxon")) { taxon = it }
                Segmented(Measure.entries, measure, { it.label }) { measure = it }
                Segmented(Period.entries, period, { it.label }) { next ->
                    period = next
                    sliderValue = (if (next == Period.Year) year else month).toFloat()
                }
                Row(Modifier.fillMaxWidth()) {
                    Text(if (period == Period.Year) "Year" else "Month", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (period == Period.Year) {
                            sliderValue.roundToInt().toString()
                        } else {
                            DateFormatSymbols.getInstance().months[sliderValue.roundToInt() - 1]
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                val range = if (period == Period.Year) 1980f..2025f else 1f..12f
                Slider(
                    value = sliderValue,
                    onValueChange = { sliderValue = it.roundToInt().toFloat() },
                    valueRange = range,
                    steps = (range.endInclusive - range.start).toInt() - 1,
                    modifier = Modifier.testTag("gbif-slider"),
                )
                Text(
                    status(error, loading, result, precision, maxValue, measure),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error == null) MaterialTheme.colorScheme.onSurfaceVariant else Color.Red,
                    modifier = Modifier.testTag("gbif-status"),
                )
                Text(
                    "Occurrence data: GBIF.org. Counts follow where people look as much as where species live.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun whereClause(
    taxon: Taxon,
    period: Period,
    year: Int,
    month: Int,
): JSONArray {
    fun get(name: String) = JSONArray().put("get").put(name)
    val all = JSONArray().put("all").put(JSONArray().put("==").put(get("class")).put(taxon.gbif))
    if (period == Period.Year) {
        all.put(JSONArray().put("==").put(get("year")).put(year))
    } else {
        all.put(JSONArray().put(">=").put(get("year")).put(2010))
        all.put(JSONArray().put("==").put(get("month")).put(month))
    }
    return all
}

private fun speciesQuery(
    cell: String,
    where: JSONArray,
): JSONObject =
    JSONObject()
        .put("source", "occurrences")
        .put("bbox", JSONArray(CloudQuery.geohashBounds(cell)))
        .put(
            "where",
            JSONArray()
                .put("all")
                .put(where)
                .put(JSONArray().put("!=").put(JSONArray().put("get").put("species")).put(JSONObject.NULL)),
        ).put(
            "aggregate",
            JSONObject()
                .put("groupBy", JSONArray().put(JSONArray().put("get").put("species")))
                .put("metrics", JSONObject().put("n", JSONArray().put("count")))
                .put("orderBy", JSONArray().put(JSONArray().put("n").put("desc")))
                .put("limit", 5),
        )

private suspend fun describe(
    context: Context,
    rows: List<SpeciesRow>,
    cls: String,
): List<SpeciesRow> =
    coroutineScope {
        rows
            .map { row -> async { SpeciesRow(row.name, row.n, GbifTaxa.describe(context, row.name, cls)) } }
            .awaitAll()
    }

private fun status(
    error: String?,
    loading: Boolean,
    result: CloudQuery.Result?,
    precision: Int,
    maxValue: Int,
    measure: Measure,
): String {
    if (error != null) return error
    if (loading) return "Querying…"
    result ?: return ""
    var text =
        String.format(
            Locale.getDefault(),
            "%,d cells · geohash %d · max %,d · %.1f MB",
            result.features.size,
            precision,
            maxValue,
            result.bytesBilled / 1e6,
        )
    if (measure.key in result.approximate) text += " · species counts are estimates"
    return text
}

/**
 * Shown over the middle of the map while BigQuery answers. It appears after
 * 150 ms so that a quick answer does not flash, and it takes no touches, so the
 * map can still be moved, which starts the next query.
 */
@Composable
private fun QueryingOverlay(modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(150)
        visible = true
    }
    if (!visible) return
    Card(modifier.testTag("gbif-querying")) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
            Text("Querying BigQuery…", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = {},
            ) { Text(label(option), style = MaterialTheme.typography.labelMedium, maxLines = 1) }
        }
    }
}

@Composable
private fun SpeciesBubble(
    taxon: Taxon,
    measure: Measure,
    selected: Selected,
) {
    // Observed, so that the numbers follow a locale change.
    val locale = LocalConfiguration.current.locales[0]
    Column(Modifier.width(240.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "${taxon.label} · ${measure.label}: ${String.format(locale, "%,d", selected.value)}",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.Black,
        )
        Text("Most recorded here", fontSize = 11.sp, color = Color.Gray)
        val species = selected.species
        if (species == null) {
            Text("Looking up species…", fontSize = 13.sp, color = Color.Black)
        } else {
            species.forEach { row ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(40.dp)) {
                        row.info?.icon?.let {
                            Image(it.asImageBitmap(), contentDescription = null, Modifier.size(40.dp))
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        val common = row.info?.commonName
                        if (common != null) {
                            Text(common, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.Black)
                            Text(row.name, fontSize = 11.sp, fontStyle = FontStyle.Italic, color = Color.Gray)
                        } else {
                            Text(row.name, fontSize = 13.sp, fontStyle = FontStyle.Italic, color = Color.Black)
                        }
                    }
                    Text(String.format(locale, "%,d", row.n), fontSize = 13.sp, color = Color.Gray)
                }
            }
        }
        Text("Names: GBIF species API", fontSize = 10.sp, color = Color.Gray)
    }
}

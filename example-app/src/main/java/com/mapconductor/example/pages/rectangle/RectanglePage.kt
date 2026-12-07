package com.mapconductor.example.pages.rectangle

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.mapconductor.compose.marker.Marker
import com.mapconductor.compose.rectangle.Rectangle
import com.mapconductor.compose.rectangle.Rectangles
import com.mapconductor.core.features.GeoPoint
import com.mapconductor.core.features.GeoRectBounds
import com.mapconductor.core.map.MapCameraPosition
import com.mapconductor.core.map.MapViewStateInterface
import com.mapconductor.core.marker.ColorDefaultIcon
import com.mapconductor.core.marker.MarkerState
import com.mapconductor.core.rectangle.RectangleState
import com.mapconductor.example.MapViewContainer
import com.mapconductor.example.ui.DefaultMapViewItems
import com.mapconductor.example.ui.DemoMapPageScaffold

/**
 * Rectangles around Tokyo Station.
 *
 * The orange rectangle follows its two corner markers: dragging one assigns
 * new bounds to the same `RectangleState`, which reshapes it in place. The
 * grid to the east is one `Rectangles` call of 100 cells; tapping a cell
 * toggles its colour.
 */
@Composable
fun RectanglePage(
    modifier: Modifier = Modifier,
    onToggleSidebar: () -> Unit = {},
) {
    var mapViewState by remember { mutableStateOf<MapViewStateInterface<*>?>(null) }
    var message by remember { mutableStateOf("drag SW/NE, or tap a cell of the grid") }

    val area =
        remember {
            RectangleState(
                bounds = GeoRectBounds(GeoPoint(35.6745, 139.7580), GeoPoint(35.6855, 139.7720)),
                id = "area",
                strokeColor = Color(0xFFEA580C),
                strokeWidth = 3.dp,
                fillColor = Color(0x33EA580C),
                onClick = { event ->
                    val at = "%.4f, %.4f".format(event.clicked.latitude, event.clicked.longitude)
                    message = "area tapped at $at"
                },
            )
        }

    fun cornerMoved(dragged: MarkerState) {
        val sw = area.bounds.southWest ?: return
        val ne = area.bounds.northEast ?: return
        val point = GeoPoint.from(dragged.position)
        val (a, b) = if (dragged.id == "rect-sw") point to ne else sw to point
        area.bounds =
            GeoRectBounds(
                GeoPoint(minOf(a.latitude, b.latitude), minOf(a.longitude, b.longitude)),
                GeoPoint(maxOf(a.latitude, b.latitude), maxOf(a.longitude, b.longitude)),
            )
    }
    val swMarker = remember { corner("rect-sw", "SW", Color(0xFF1D4ED8), GeoPoint(35.6745, 139.7580), ::cornerMoved) }
    val neMarker = remember { corner("rect-ne", "NE", Color(0xFFB91C1C), GeoPoint(35.6855, 139.7720), ::cornerMoved) }

    val grid =
        remember {
            val off = Color(0x332563EB)
            val on = Color(0xCC2563EB)
            val step = 0.0009
            List(100) { i ->
                val row = i / 10
                val col = i % 10
                val south = 35.6705 + row * step
                val west = 139.7740 + col * step
                RectangleState(
                    bounds = GeoRectBounds(GeoPoint(south, west), GeoPoint(south + step * 0.9, west + step * 0.9)),
                    id = "cell-$row-$col",
                    strokeColor = Color(0xFF1E3A8A),
                    strokeWidth = 1.dp,
                    fillColor = off,
                    onClick = { event ->
                        val cell = event.state
                        cell.fillColor = if (cell.fillColor == on) off else on
                        message = "cell ${cell.id} ${if (cell.fillColor == on) "on" else "off"}"
                    },
                )
            }
        }

    val initCameraPosition =
        remember {
            MapCameraPosition(
                position = GeoPoint.fromLatLong(latitude = 35.6812, longitude = 139.7671),
                zoom = 14.0,
                bearing = 0.0,
                tilt = 0.0,
                paddings = null,
            )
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
                    Rectangles(grid)
                    Rectangle(area)
                    Marker(swMarker)
                    Marker(neMarker)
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
                    Text(message, fontSize = 12.sp, modifier = Modifier.testTag("rectangleMessage"))
                }
            }
        }
    }
}

/** A draggable corner of the orange rectangle. */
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

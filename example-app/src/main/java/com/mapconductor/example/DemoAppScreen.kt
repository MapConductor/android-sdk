package com.mapconductor.example

import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.mapconductor.core.marker.ImageIcon
import com.mapconductor.example.navigation.NavigationViewModel
import com.mapconductor.example.pages.circle.AntennaHorizonsPage
import com.mapconductor.example.pages.circle.CircleMapPage
import com.mapconductor.example.pages.cloud.GbifBiodiversityPage
import com.mapconductor.example.pages.geojson.basic.BasicGeoJSONMapPage
import com.mapconductor.example.pages.geojson.layer.GeoJSONLayerMapPage
import com.mapconductor.example.pages.geopackage.GeoPackagePage
import com.mapconductor.example.pages.groundimage.GroundImageMapPage
import com.mapconductor.example.pages.groundimage.GroundImageResources
import com.mapconductor.example.pages.heatmaplayer.HeatmapLayerPage
import com.mapconductor.example.pages.infobubble.MultipleBubblesPage
import com.mapconductor.example.pages.infobubble.RichContentBubblePage
import com.mapconductor.example.pages.infobubble.SimpleTextBubblePage
import com.mapconductor.example.pages.infobubble.StyledInfoBubblePage
import com.mapconductor.example.pages.kml.KMLMapPage
import com.mapconductor.example.pages.map.basic.StoreMapPage
import com.mapconductor.example.pages.map.camerarestriction.CameraRestrictionMapPage
import com.mapconductor.example.pages.map.camerasync.CameraSyncPage
import com.mapconductor.example.pages.map.design.MapDesignMapPage
import com.mapconductor.example.pages.map.fitbounds.FitBoundsMapPage
import com.mapconductor.example.pages.map.flyto.FlyToMapIcons
import com.mapconductor.example.pages.map.flyto.FlyToMapPage
import com.mapconductor.example.pages.map.projected.ProjectedCoordinatesPage
import com.mapconductor.example.pages.map.tilt.TiltMapPage
import com.mapconductor.example.pages.map.uisettings.UISettingsMapPage
import com.mapconductor.example.pages.map.visibleregion.VisibleRegionPage
import com.mapconductor.example.pages.marker.animation.AnimationMapPage
import com.mapconductor.example.pages.marker.icons.MarkerBasicPage
import com.mapconductor.example.pages.marker.labelposition.MarkerLabelPositionPage
import com.mapconductor.example.pages.marker.postoffice.PostOfficePage
import com.mapconductor.example.pages.marker.postofficecluster.MarkerClusterMapPage as PostOfficeClusterMapPage
import com.mapconductor.example.pages.marker.streettree.StreetTreePage
import com.mapconductor.example.pages.offlinemap.OfflineMapPage
import com.mapconductor.example.pages.pmtiles.PMTilesPage
import com.mapconductor.example.pages.polygon.basic.PolygonMapPage
import com.mapconductor.example.pages.polygon.boston.BostonBuildingsPage
import com.mapconductor.example.pages.polygon.click.PolygonClickPage
import com.mapconductor.example.pages.polygon.collection.PolygonsMapPage
import com.mapconductor.example.pages.polygon.geodesic.PolygonGeodesicPage
import com.mapconductor.example.pages.polygon.hole.HolePolygonMapPage
import com.mapconductor.example.pages.polyline.PolylineClickMapPage
import com.mapconductor.example.pages.polyline.PolylineMapPage
import com.mapconductor.example.pages.polyline.boston.BostonRoadsPage
import com.mapconductor.example.pages.rasterlayer.RasterHeaderProbePage
import com.mapconductor.example.pages.rasterlayer.RasterLayerMapPage
import com.mapconductor.example.pages.rectangle.RectanglePage
import com.mapconductor.example.pages.startup.StartUpPage
import com.mapconductor.example.pages.vectorstyle.VectorStylePage
import com.mapconductor.example.pages.vectortile.VectorTilePage
import com.mapconductor.example.ui.sidebar.Sidebar
import com.mapconductor.example.ui.sidebar.SidebarItem
import com.mapconductor.example.ui.sidebar.SidebarSection
import com.mapconductor.example.ui.theme.AppTheme

@Composable
fun DemoAppScreen(initPage: String = "map") {
    val navigationViewModel: NavigationViewModel = remember { NavigationViewModel(initPage) }

    val currentPage by navigationViewModel.currentPage
    val isSidebarExpanded by navigationViewModel.isSidebarExpanded
    val context = LocalContext.current
    val flyToMapPageIcons =
        remember {
            FlyToMapIcons(
                honolulu = ContextCompat.getDrawable(context, R.drawable.honolulu)!!,
                tokyo = ContextCompat.getDrawable(context, R.drawable.tokyo)!!,
                london = ContextCompat.getDrawable(context, R.drawable.london)!!,
                newYork = ContextCompat.getDrawable(context, R.drawable.newyork)!!,
                sydney = ContextCompat.getDrawable(context, R.drawable.sydney)!!,
            )
        }

    val groundImageResources =
        remember {
            GroundImageResources(
                image = ContextCompat.getDrawable(context, R.drawable.university_of_eswatini)!!,
            )
        }
    val postOfficeIcon =
        remember {
            val baseicon = AppCompatResources.getDrawable(context, R.drawable.postoffice)!!
            ImageIcon(
                image = baseicon,
                scale = 0.5f,
            )
        }

    val sidebarSections =
        listOf(
            SidebarSection(
                title = "Map",
                items =
                    listOf(
                        SidebarItem(id = "map-basic", title = "Map"),
                        SidebarItem(id = "tilt-map", title = "Tilt Map"),
                        SidebarItem(id = "ui-settings", title = "UI Settings"),
                        SidebarItem(id = "map-flyTo", title = "Move Camera"),
                        SidebarItem(id = "map-fitBounds", title = "Fit Bounds"),
                        SidebarItem(id = "map-design", title = "Map Design"),
                        SidebarItem(id = "map-visibleregion", title = "Visible Region"),
                        SidebarItem(id = "map-projected", title = "Projected Coordinates"),
                        SidebarItem(id = "map-camerasync", title = "Camera Sync"),
                        SidebarItem(id = "camera-restriction", title = "Camera Restriction"),
                    ),
            ),
            SidebarSection(
                title = "Info Bubble",
                items =
                    listOf(
                        SidebarItem(id = "simple-info-bubble", title = "Simple Text Bubble"),
                        SidebarItem(id = "styled-info-bubble", title = "Custom Styled Bubble"),
                        SidebarItem(id = "rich-content-info-bubble", title = "Rich Content Bubble"),
                        SidebarItem(id = "multiple-info-bubbles", title = "Multiple Bubbles"),
                    ),
            ),
            SidebarSection(
                title = "Marker",
                items =
                    listOf(
                        SidebarItem(id = "marker-basic", title = "Marker"),
                        SidebarItem(id = "marker-label-position", title = "Marker Label Position"),
                        SidebarItem(id = "marker-animation", title = "Marker Animation"),
                        SidebarItem(id = "marker-postoffice", title = "Bunch of Markers"),
                        SidebarItem(id = "marker-postoffice-cluster", title = "Marker Clustering"),
                        SidebarItem(id = "marker-streettree", title = "Street Trees"),
                    ),
            ),
            SidebarSection(
                title = "Circle",
                items =
                    listOf(
                        SidebarItem(id = "circle", title = "Circle"),
                        SidebarItem(id = "antenna-horizons", title = "US Antenna Horizons"),
                    ),
            ),
            SidebarSection(
                title = "Ground Image",
                items = listOf(SidebarItem(id = "groundImage", title = "Ground Image")),
            ),
            SidebarSection(
                title = "Polyline",
                items =
                    listOf(
                        SidebarItem(id = "polyline", title = "Polyline"),
                        SidebarItem(id = "polyline-click", title = "Polyline Click"),
                        SidebarItem(id = "boston-roads", title = "Boston Roads"),
                    ),
            ),
            SidebarSection(
                title = "Polygon",
                items =
                    listOf(
                        SidebarItem(id = "polygon", title = "Polygon"),
                        SidebarItem(id = "polygon-click", title = "Polygon Click"),
                        SidebarItem(id = "polygon-geodesic", title = "Geodesic Polygons"),
                        SidebarItem(id = "polygon-hole", title = "Hole Polygon"),
                        SidebarItem(id = "polygons", title = "Polygons"),
                        SidebarItem(id = "boston-buildings", title = "Boston Buildings"),
                    ),
            ),
            SidebarSection(
                title = "Rectangle",
                items = listOf(SidebarItem(id = "rectangle", title = "Rectangle")),
            ),
            SidebarSection(
                title = "Raster Layer",
                items = listOf(SidebarItem(id = "raster-layer", title = "Raster Layer")),
            ),
            SidebarSection(
                title = "Heatmap Layer",
                items = listOf(SidebarItem(id = "heatmap-overlay", title = "Heatmap Overlay")),
            ),
            SidebarSection(
                title = "Vector Tile Layer",
                items =
                    listOf(
                        SidebarItem(id = "vector-tile", title = "MapLibre Style"),
                        SidebarItem(id = "vector-style", title = "Style Adjustments"),
                        SidebarItem(id = "offline-map", title = "Offline Map"),
                        SidebarItem(id = "pmtiles", title = "PMTiles"),
                        SidebarItem(id = "geopackage", title = "GeoPackage"),
                    ),
            ),
            SidebarSection(
                title = "GeoJSON",
                items =
                    listOf(
                        SidebarItem(id = "geojson-basic", title = "Basic GeoJSON"),
                        SidebarItem(id = "geojson-layer", title = "GeoJSON Layer"),
                    ),
            ),
            SidebarSection(
                title = "KML",
                items = listOf(SidebarItem(id = "kml-layer", title = "KML Layer")),
            ),
            SidebarSection(
                title = "Cloud",
                items = listOf(SidebarItem(id = "gbif-japan", title = "Biodiversity in Japan (GBIF)")),
            ),
        )

    AppTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            // Main content
            Box(modifier = Modifier.fillMaxSize()) {
                when (currentPage) {
                    "startup" -> {
                        StartUpPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "simple-info-bubble" -> {
                        SimpleTextBubblePage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "styled-info-bubble" -> {
                        StyledInfoBubblePage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "rich-content-info-bubble" -> {
                        RichContentBubblePage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "multiple-info-bubbles" -> {
                        MultipleBubblesPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "camera-restriction" -> {
                        CameraRestrictionMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "ui-settings" -> {
                        UISettingsMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "map-basic" -> {
                        StoreMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "map-design" -> {
                        MapDesignMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "map-visibleregion" -> {
                        VisibleRegionPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
//                        ZoomCalibrationPage(
//                            onToggleSidebar = navigationViewModel::toggleSidebar,
//                        )
                    }

                    "map-projected" -> {
                        ProjectedCoordinatesPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "map-camerasync" -> {
                        CameraSyncPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "map-flyTo" -> {
                        FlyToMapPage(
                            icons = flyToMapPageIcons,
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "map-fitBounds" -> {
                        FitBoundsMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "marker-basic" -> {
                        MarkerBasicPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "marker-label-position" -> {
                        MarkerLabelPositionPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "marker-animation" -> {
                        AnimationMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "marker-postoffice" -> {
                        PostOfficePage(
                            postOfficeIcon = postOfficeIcon,
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "marker-postoffice-cluster" -> {
                        PostOfficeClusterMapPage(
                            postOfficeIcon = postOfficeIcon,
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "marker-streettree" -> {
                        StreetTreePage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "circle" -> {
                        CircleMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "polyline" -> {
                        PolylineMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "polyline-click" -> {
                        PolylineClickMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "polygon" -> {
                        PolygonMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "polygon-click" -> {
                        PolygonClickPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "polygon-geodesic" -> {
                        PolygonGeodesicPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "polygon-hole" -> {
                        HolePolygonMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "polygons" -> {
                        PolygonsMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "boston-buildings" -> {
                        BostonBuildingsPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "antenna-horizons" -> {
                        AntennaHorizonsPage(onToggleSidebar = navigationViewModel::toggleSidebar)
                    }

                    "boston-roads" -> {
                        BostonRoadsPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "groundImage" -> {
                        GroundImageMapPage(
                            groundImageResources = groundImageResources,
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "raster-layer" -> {
                        RasterLayerMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }
                    // 計測専用。サイドバーには出さない（RasterHeaderInstrumentedTest が使う）。
                    "raster-header" -> {
                        RasterHeaderProbePage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "heatmap-overlay" -> {
                        HeatmapLayerPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "vector-tile" -> {
                        VectorTilePage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "vector-style" -> {
                        VectorStylePage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "rectangle" -> {
                        RectanglePage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "pmtiles" -> {
                        PMTilesPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "geopackage" -> {
                        GeoPackagePage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "offline-map" -> {
                        OfflineMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "geojson-basic" -> {
                        BasicGeoJSONMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "geojson-layer" -> {
                        GeoJSONLayerMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "kml-layer" -> {
                        KMLMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }

                    "gbif-japan" -> {
                        GbifBiodiversityPage(onToggleSidebar = navigationViewModel::toggleSidebar)
                    }

                    "tilt-map" -> {
                        TiltMapPage(
                            onToggleSidebar = navigationViewModel::toggleSidebar,
                        )
                    }
                }
            }

            // Overlay sidebar
            Sidebar(
                sections = sidebarSections,
                selectedItemId = currentPage,
                onItemClick = { item ->
                    navigationViewModel.navigateTo(item.id)
                },
                isExpanded = isSidebarExpanded,
                onToggleSidebar = navigationViewModel::toggleSidebar,
            )
        }
    }
}

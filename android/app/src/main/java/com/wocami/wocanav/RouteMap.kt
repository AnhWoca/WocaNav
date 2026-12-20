package com.wocami.wocanav

import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.ui.theme.*
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point as GeoPoint

internal data class MapScene(val routes: List<Route>, val selected: Int, val color: Int, val theme: MapStyle,
                             val fix: Fix?, val navigating: Boolean)

// Robolectric has no native MapLibre renderer. Screenshot tests provide a local map for this slot.
internal val LocalMapFixture = staticCompositionLocalOf<(@Composable (MapScene) -> Unit)?> { null }

@Composable
internal fun RouteMap(routes: List<Route>, selected: Int, settings: DisplaySettings, theme: MapStyle,
                      fix: Fix? = null, navigating: Boolean = false, recenter: Int = 0,
                      select: (Int) -> Unit) {
    val scene = MapScene(routes, selected, routeColors[settings.color].toInt(), theme, fix, navigating)
    Box(Modifier.fillMaxSize().clipToBounds()) {
        val fixture = LocalMapFixture.current
        if (fixture != null) fixture(scene)
        else key(theme, scene.color) { LiveMap(scene, recenter, select) }
        Text("© OpenStreetMap · OpenFreeMap", Modifier.align(Alignment.BottomStart)
            .padding(start = 8.dp, bottom = if (navigating) 202.dp else 6.dp)
            .background(Panel.copy(.88f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
            style = body(11), color = Muted)
    }
}

private fun Point.geo() = GeoPoint.fromLngLat(lng, lat)
private fun Point.position() = LatLng(lat, lng)

private class MapLayers(val map: MapLibreMap, private val style: Style, color: Int) {
    private val empty = FeatureCollection.fromFeatures(emptyList())
    private fun source(id: String) = GeoJsonSource(id, empty).also(style::addSource)
    private val grey = List(2) { source("alternate$it") }
    private val primary = List(2) { source("selected$it") }
    private val lines = mutableListOf<List<LineLayer>>()
    private var shown = -1
    private val end = source("destination")
    private val start = source("origin")
    private val puck = source("position")
    private var alternatives = emptyList<Int>()
    private var bearing = 0.0
    private var located = false

    init {
        fun line(name: String, source: String, tint: Int, width: Float) =
            LineLayer(name, source).withProperties(lineColor(tint), lineWidth(width),
                lineJoin("round"), lineCap("round")).also(style::addLayer)
        fun dot(name: String, tint: Int, size: Float) {
            style.addLayer(CircleLayer(name, name).withProperties(circleColor(tint), circleRadius(size),
                circleStrokeColor(android.graphics.Color.WHITE), circleStrokeWidth(3f)))
        }
        grey.indices.forEach { line("alt$it", "alternate$it", 0xff929ca9.toInt(), 6f) }
        for (i in primary.indices) {
            lines += listOf(line("outline$i", "selected$i", 0xfff5f9ff.toInt(), 10f),
                line("chosen$i", "selected$i", color, 6.5f))
            lines[i].forEach {
                it.setProperties(lineOpacity(0f))
                it.lineOpacityTransition = TransitionOptions(320, 0)
            }
        }
        dot("origin", color, 5f)
        dot("destination", 0xffbb3c50.toInt(), 7f)
        style.addLayer(CircleLayer("halo", "position").withProperties(circleColor(color), circleRadius(23f), circleOpacity(.23f)))
        dot("position", color, 10f)
    }

    fun draw(scene: MapScene, padding: Int) {
        val route = scene.routes[scene.selected]
        fun shape(r: Route) = LineString.fromLngLats(r.points.map { it.geo() })
        alternatives = scene.routes.indices.filter { it != scene.selected }.take(2)
        for (i in grey.indices) {
            val other = alternatives.getOrNull(i)
            if (other == null) grey[i].setGeoJson(empty) else grey[i].setGeoJson(shape(scene.routes[other]))
        }
        // Keep the previous geometry visible while the new source is being tiled.
        shown = (shown + 1) % primary.size
        primary[shown].setGeoJson(shape(route))
        lines.forEachIndexed { index, pair ->
            pair.forEach { it.setProperties(lineOpacity(if (index == shown) 1f else 0f)) }
        }
        end.setGeoJson(route.points.last().geo())
        if (!scene.navigating) start.setGeoJson(route.points.first().geo())
        if (!scene.navigating || !located && scene.fix == null) {
            val bounds = LatLngBounds.Builder().includes(scene.routes.flatMap { r -> r.points.map { it.position() } }).build()
            map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, padding))
        }
    }

    fun pick(point: LatLng, radius: Float): Int? {
        val p = map.projection.toScreenLocation(point)
        val box = RectF(p.x - radius, p.y - radius, p.x + radius, p.y + radius)
        return alternatives.indices.firstOrNull { map.queryRenderedFeatures(box, "alt$it").isNotEmpty() }
            ?.let { alternatives[it] }
    }

    fun follow(fix: Fix?, following: Boolean, navigating: Boolean) {
        if (fix == null) {
            puck.setGeoJson(empty)
            return
        }
        puck.setGeoJson(fix.point.geo())
        val camera = MapCamera.from(fix, bearing)
        bearing = camera.bearing
        if (!following) return
        if (navigating) {
            val h = map.height
            map.setPadding(0, (h * .38f).toInt(), 0, (h * .12f).toInt())
        } else map.setPadding(0, 0, 0, 0)
        val update = CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
            .target(fix.point.position()).bearing(bearing).zoom(camera.zoom).build())
        if (located) map.easeCamera(update, 900, false) else map.moveCamera(update)
        located = true
    }
}

@Composable
private fun LiveMap(scene: MapScene, recenter: Int, select: (Int) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val density = LocalDensity.current.density
    val pick by rememberUpdatedState(select)
    var following by remember { mutableStateOf(true) }
    var touchedAt by remember { mutableStateOf(0L) }
    LaunchedEffect(recenter) { following = true }
    // Like car navigation apps: after the rider pans away, snap back to the bike after 8 s.
    LaunchedEffect(following, touchedAt, scene.navigating) {
        if (!following && scene.navigating) { kotlinx.coroutines.delay(8_000); following = true }
    }
    var layers by remember { mutableStateOf<MapLayers?>(null) }
    val view = remember {
        MapLibre.getInstance(context)
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)
            .logoEnabled(false).attributionEnabled(false).compassEnabled(false)).also { it.onCreate(null) }
    }
    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
    DisposableEffect(view, lifecycle) {
        var disposed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        view.getMapAsync { map ->
            if (!disposed) map.setStyle(scene.theme.url) { style ->
                if (!disposed) {
                    val renderer = MapLayers(map, style, scene.color)
                    layers = renderer
                    map.addOnCameraMoveStartedListener { reason ->
                        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                            following = false
                            touchedAt = System.currentTimeMillis()
                        }
                    }
                    map.addOnMapClickListener { point ->
                        renderer.pick(point, 14 * density)?.let { pick(it); true } ?: false
                    }
                }
            }
        }
        onDispose {
            disposed = true
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
            view.onDestroy()
        }
    }
    LaunchedEffect(layers, scene.routes, scene.selected) { layers?.draw(scene, (26 * density).toInt()) }
    LaunchedEffect(layers, scene.fix, recenter, following) { layers?.follow(scene.fix, following, scene.navigating) }
}

package com.wocami.wocanav

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import com.wocami.wocanav.nav.MapCamera
import com.wocami.wocanav.nav.MapStyle
import com.wocami.wocanav.nav.Point
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.update
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.snapshotter.MapSnapshotter
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point as GeoPoint
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Created and used on NavService's main looper. Keep the style and tiles warm between fixes. */
internal class BandMapRenderer(private val context: Context, theme: MapStyle, route: List<Point>?,
                               private val options: DisplaySettings, width: Int = MapCamera.WIDTH,
                               height: Int = MapCamera.HEIGHT) {
    private val snapshotter: MapSnapshotter

    init {
        MapLibre.getInstance(context)
        OfflineManager.getInstance(context).setMaximumAmbientCacheSize(100L * 1024 * 1024, null)
        val style = Style.Builder().fromUri(theme.url)
        if (route != null) {
            val line = LineString.fromLngLats(route.map { GeoPoint.fromLngLat(it.lng, it.lat) })
            style.withSource(GeoJsonSource("route", line))
                .withLayer(routeLayer("route-casing", Color.WHITE, 9f))
                .withLayer(routeLayer("route-blue", routeColors[options.color].toInt(), 5f))
        }
        snapshotter = MapSnapshotter(context, MapSnapshotter.Options(width, height)
            .withPixelRatio(1f).withStyleBuilder(style).withLogo(false).withAttribution(false))
    }

    private fun routeLayer(id: String, color: Int, width: Float) = LineLayer(id, "route")
        .withProperties(lineColor(color), lineWidth(width), lineCap("round"), lineJoin("round"))

    suspend fun snapshot(camera: MapCamera, center: Point = camera.center()): Bitmap {
        snapshotter.setCameraPosition(CameraPosition.Builder().target(LatLng(center.lat, center.lng))
            .bearing(camera.bearing).tilt(0.0).zoom(camera.zoom).build())
        return try {
            withTimeoutOrNull(15000) {
                suspendCancellableCoroutine<Bitmap> { result ->
                    snapshotter.start({ result.resume(it.bitmap) }, { result.resumeWithException(IllegalStateException(it)) })
                }
            } ?: error("Quá thời gian dựng bản đồ")
        } catch (e: Exception) {
            snapshotter.cancel()
            throw e
        }
    }

    suspend fun render(id: Int, camera: MapCamera): BandImage {
        val start = SystemClock.elapsedRealtime()
        val bitmap = snapshot(camera)
        val renderMs = SystemClock.elapsedRealtime() - start
        val image = try {
            withContext(Dispatchers.Default) {
                check(bitmap.width == MapCamera.WIDTH && bitmap.height == MapCamera.HEIGHT)
                val out = ByteArrayOutputStream()
                for (quality in listOf(35, 50, 65)[options.quality] downTo 0 step 5) {
                    ensureActive()
                    out.reset()
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out))
                    if (out.size() < 25_000) break
                }
                BandImage.encode(id, out.toByteArray())
            }
        } catch (e: Throwable) {
            bitmap.recycle()
            throw e
        }
        NavRuntime.status.update { it.copy(bandMap = bitmap) }
        NavRuntime.record("Bản đồ id=$id bytes=${image.bytes} chunks=${image.chunks.size} render=${renderMs}ms")
        return image.copy(renderMs = renderMs)
    }
}

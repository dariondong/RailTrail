package dev.dariondong.railtrail.ui

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.min
import kotlin.math.sinh
import kotlin.math.tan

data class MapCamera(
    val lon: Double = 104.0,
    val lat: Double = 35.0,
    val zoom: Double = 4.0,
)

object Projection {
    const val MIN_ZOOM = 2.5
    const val MAX_ZOOM = 15.5
    const val TILE_WORLD = 512.0
    const val PATH_SCALE = 10_000_000.0
    private const val MAX_LAT = 85.05112878

    fun clampLat(lat: Double): Double = lat.coerceIn(-MAX_LAT, MAX_LAT)

    fun mercX(lon: Double): Double = (lon + 180.0) / 360.0

    fun mercY(lat: Double): Double {
        val rad = clampLat(lat) * PI / 180.0
        val y = ln(tan(rad) + 1.0 / cos(rad))
        return (1.0 - y / PI) / 2.0
    }

    fun lonOf(x: Double): Double = x * 360.0 - 180.0

    fun latOf(y: Double): Double {
        val n = PI * (1.0 - 2.0 * y)
        return 180.0 / PI * atan(sinh(n))
    }

    fun worldSize(zoom: Double): Double = TILE_WORLD * Math.pow(2.0, zoom)

    fun project(camera: MapCamera, w: Int, h: Int, lon: Double, lat: Double): DoubleArray {
        val ws = worldSize(camera.zoom)
        val x = (mercX(lon) - mercX(camera.lon)) * ws + w / 2.0
        val y = (mercY(lat) - mercY(camera.lat)) * ws + h / 2.0
        return doubleArrayOf(x, y)
    }

    fun unproject(camera: MapCamera, w: Int, h: Int, x: Double, y: Double): DoubleArray {
        val ws = worldSize(camera.zoom)
        val mx = mercX(camera.lon) + (x - w / 2.0) / ws
        val my = mercY(camera.lat) + (y - h / 2.0) / ws
        return doubleArrayOf(lonOf(mx), latOf(my))
    }

    /**
     * Apply a pinch/pan gesture around the screen point [centroidX], [centroidY].
     *
     * The previous implementation mixed world pixels at the old zoom with a
     * camera position expressed at the new zoom, so zooming drifted the map
     * towards the top-left. Keep both the old and new scale in the formula.
     */
    fun applyGesture(
        camera: MapCamera,
        w: Int,
        h: Int,
        centroidX: Double,
        centroidY: Double,
        panX: Double,
        panY: Double,
        zoomFactor: Double,
    ): MapCamera {
        if (w <= 0 || h <= 0) return camera
        val factor = if (zoomFactor.isFinite() && zoomFactor > 0.0) zoomFactor else 1.0
        val newZoom = (camera.zoom + ln(factor) / ln(2.0)).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val oldWorld = worldSize(camera.zoom)
        val newWorld = worldSize(newZoom)
        val qx = centroidX - w / 2.0
        val qy = centroidY - h / 2.0
        // A world point at q in the old camera must end up at q + pan, while
        // the scale changes from oldWorld to newWorld.
        val cx = mercX(camera.lon) + qx / oldWorld - (qx + panX) / newWorld
        val cy = mercY(camera.lat) + qy / oldWorld - (qy + panY) / newWorld
        return MapCamera(lonOf(cx), latOf(cy), newZoom)
    }

    data class Fit(
        val camera: MapCamera,
    )

    fun fitBounds(
        minLon: Double,
        minLat: Double,
        maxLon: Double,
        maxLat: Double,
        w: Int,
        h: Int,
        padLeft: Float,
        padTop: Float,
        padRight: Float,
        padBottom: Float,
        maxZoom: Double = 10.0,
    ): MapCamera? {
        if (w <= 0 || h <= 0) return null
        val dx = mercX(maxLon) - mercX(minLon)
        val dy = mercY(minLat) - mercY(maxLat)
        if (dx <= 0 || dy <= 0) return null
        val availW = (w - padLeft - padRight).coerceAtLeast(20f)
        val availH = (h - padTop - padBottom).coerceAtLeast(20f)
        val zoom = min(
            log2(availW / (dx * TILE_WORLD)),
            log2(availH / (dy * TILE_WORLD)),
        ).coerceIn(MIN_ZOOM, maxZoom)
        val ws = worldSize(zoom)
        val bcx = (mercX(minLon) + mercX(maxLon)) / 2.0
        val bcy = (mercY(minLat) + mercY(maxLat)) / 2.0
        val desiredX = padLeft + availW / 2.0
        val desiredY = padTop + availH / 2.0
        val camX = bcx * ws - (desiredX - w / 2.0)
        val camY = bcy * ws - (desiredY - h / 2.0)
        return MapCamera(lonOf(camX / ws), latOf(camY / ws), zoom)
    }
}

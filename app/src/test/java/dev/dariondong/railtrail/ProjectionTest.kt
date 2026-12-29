package dev.dariondong.railtrail

import dev.dariondong.railtrail.ui.MapCamera
import dev.dariondong.railtrail.ui.Projection
import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectionTest {
    private val w = 1080
    private val h = 2400
    private val camera = MapCamera(lon = 116.4, lat = 39.9, zoom = 8.0)

    @Test
    fun zoomAtCenterKeepsCenter() {
        val out = Projection.applyGesture(camera, w, h, w / 2.0, h / 2.0, 0.0, 0.0, 2.0)
        assertEquals(camera.lon, out.lon, 1e-9)
        assertEquals(camera.lat, out.lat, 1e-9)
        assertEquals(9.0, out.zoom, 1e-9)
    }

    @Test
    fun zoomKeepsWorldPointUnderFingers() {
        val x = 270.0
        val y = 500.0
        val world = Projection.unproject(camera, w, h, x, y)
        val out = Projection.applyGesture(camera, w, h, x, y, 0.0, 0.0, 1.7)
        val screen = Projection.project(out, w, h, world[0], world[1])
        assertEquals(x, screen[0], 1e-6)
        assertEquals(y, screen[1], 1e-6)
    }

    @Test
    fun panOnlyMovesMapByPan() {
        val x = 300.0
        val y = 900.0
        val world = Projection.unproject(camera, w, h, x, y)
        val out = Projection.applyGesture(camera, w, h, x, y, 70.0, -40.0, 1.0)
        val screen = Projection.project(out, w, h, world[0], world[1])
        assertEquals(x + 70.0, screen[0], 1e-6)
        assertEquals(y - 40.0, screen[1], 1e-6)
    }
}

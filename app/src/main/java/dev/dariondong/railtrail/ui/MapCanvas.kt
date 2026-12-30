package dev.dariondong.railtrail.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import dev.dariondong.railtrail.data.Basemap
import dev.dariondong.railtrail.data.MapPoly
import dev.dariondong.railtrail.data.Model
import dev.dariondong.railtrail.util.dayStartMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private val RAIL_WIDTH_STOPS = arrayOf(
    doubleArrayOf(3.0, 0.9, 6.0, 1.7, 10.0, 3.2, 14.0, 5.0),
    doubleArrayOf(3.0, 0.7, 6.0, 1.4, 10.0, 2.6, 14.0, 4.2),
    doubleArrayOf(3.0, 0.6, 6.0, 1.2, 10.0, 2.2, 14.0, 3.6),
    doubleArrayOf(3.0, 0.3, 6.0, 0.7, 10.0, 1.5, 14.0, 2.6),
    doubleArrayOf(3.0, 0.3, 6.0, 0.7, 10.0, 1.5, 14.0, 2.6),
    doubleArrayOf(3.0, 0.3, 6.0, 0.6, 10.0, 1.3, 14.0, 2.2),
    doubleArrayOf(3.0, 0.25, 6.0, 0.55, 10.0, 1.2, 14.0, 2.2),
)

private fun interpolateStops(stops: DoubleArray, z: Double): Double {
    if (z <= stops[0]) return stops[1]
    for (i in 2 until stops.size step 2) {
        if (z <= stops[i]) {
            val f = (z - stops[i - 2]) / (stops[i] - stops[i - 2])
            return stops[i - 1] + f * (stops[i + 1] - stops[i - 1])
        }
    }
    return stops[stops.size - 1]
}

private fun railWidth(cls: Int, zoom: Double): Double =
    interpolateStops(RAIL_WIDTH_STOPS[cls.coerceIn(0, 6)], zoom)

private class CollisionGrid(private val cell: Float) {
    private val boxes = HashMap<Long, ArrayList<FloatArray>>()
    private fun key(x: Int, y: Int): Long = (x.toLong() shl 32) xor (y.toLong() and 0xffffffffL)
    fun tryAdd(x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
        val cx0 = kotlin.math.floor((x0 - cell) / cell).toInt()
        val cx1 = kotlin.math.floor((x1 + cell) / cell).toInt()
        val cy0 = kotlin.math.floor((y0 - cell) / cell).toInt()
        val cy1 = kotlin.math.floor((y1 + cell) / cell).toInt()
        for (cx in cx0..cx1) for (cy in cy0..cy1) {
            val list = boxes[key(cx, cy)] ?: continue
            for (b in list) {
                if (x0 < b[2] && x1 > b[0] && y0 < b[3] && y1 > b[1]) return false
            }
        }
        for (cx in cx0..cx1) for (cy in cy0..cy1) {
            boxes.getOrPut(key(cx, cy)) { ArrayList() }.add(floatArrayOf(x0, y0, x1, y1))
        }
        return true
    }
}

class MapPaths(model: Model, basemap: Basemap) {
    val land = buildPolys(basemap.land)
    val provinces = buildPolys(basemap.provinces)
    val lakes = buildPolys(basemap.lakes)
    val rivers = buildLines(basemap.rivers.map { it.coords })
    val provinceLines = buildLines(basemap.provinceLines.map { it.coords })
    val nation = buildLines(basemap.nationLines.map { it.coords })
    val dash = buildLines(basemap.dashLines.map { it.coords })

    val railPaths: Array<Path> = Array(7) { Path() }
    private var trafficPaths: Array<Path>? = null

    init {
        for (e in model.edges) {
            val cls = e.cls.coerceIn(0, 6)
            val p = railPaths[cls]
            val start = e.start
            if (e.n < 2) continue
            p.moveTo(px(model.edgeLons[start].toDouble()), py(model.edgeLats[start].toDouble()))
            for (k in 1 until e.n) {
                p.lineTo(px(model.edgeLons[start + k].toDouble()), py(model.edgeLats[start + k].toDouble()))
            }
        }
    }

    fun trafficPaths(model: Model): Array<Path> {
        trafficPaths?.let { return it }
        val arr = Array(7 * 6) { Path() }
        for (e in model.edges) {
            val cls = e.cls.coerceIn(0, 6)
            val bucket = when {
                e.traffic <= 0 -> 0
                e.traffic <= 10 -> 1
                e.traffic <= 40 -> 2
                e.traffic <= 100 -> 3
                e.traffic <= 200 -> 4
                else -> 5
            }
            val p = arr[cls * 6 + bucket]
            val start = e.start
            if (e.n < 2) continue
            p.moveTo(px(model.edgeLons[start].toDouble()), py(model.edgeLats[start].toDouble()))
            for (k in 1 until e.n) {
                p.lineTo(px(model.edgeLons[start + k].toDouble()), py(model.edgeLats[start + k].toDouble()))
            }
        }
        trafficPaths = arr
        return arr
    }

    private fun buildPolys(polys: List<MapPoly>): Path {
        val path = Path()
        path.fillType = Path.FillType.EVEN_ODD
        for (poly in polys) {
            for (ring in poly.rings) {
                if (ring.size < 4) continue
                path.moveTo(px(ring[0].toDouble()), py(ring[1].toDouble()))
                var i = 2
                while (i + 1 < ring.size) {
                    path.lineTo(px(ring[i].toDouble()), py(ring[i + 1].toDouble()))
                    i += 2
                }
                path.close()
            }
        }
        return path
    }

    private fun buildLines(lines: List<FloatArray>): Path {
        val path = Path()
        for (coords in lines) {
            if (coords.size < 4) continue
            path.moveTo(px(coords[0].toDouble()), py(coords[1].toDouble()))
            var i = 2
            while (i + 1 < coords.size) {
                path.lineTo(px(coords[i].toDouble()), py(coords[i + 1].toDouble()))
                i += 2
            }
        }
        return path
    }

    companion object {
        private fun px(lon: Double): Float = (Projection.mercX(lon) * Projection.PATH_SCALE).toFloat()
        private fun py(lat: Double): Float = (Projection.mercY(lat) * Projection.PATH_SCALE).toFloat()
    }
}

private fun drawLabel(
    c: Canvas,
    text: String,
    x: Float,
    y: Float,
    size: Float,
    color: Int,
    halo: Int,
    fill: Paint,
    stroke: Paint,
    center: Boolean,
    bold: Boolean = false,
) {
    fill.textSize = size
    stroke.textSize = size
    fill.color = color
    stroke.color = halo
    fill.isFakeBoldText = bold
    stroke.isFakeBoldText = bold
    val tx = if (center) x - fill.measureText(text) / 2 else x
    stroke.style = Paint.Style.STROKE
    stroke.strokeWidth = max(1.5f, size * 0.16f)
    stroke.strokeJoin = Paint.Join.ROUND
    c.drawText(text, tx, y, stroke)
    fill.style = Paint.Style.FILL
    c.drawText(text, tx, y, fill)
}

private class StaticMapCache {
    var bitmap: Bitmap? = null
    var camera: MapCamera = MapCamera()
    var theme: RpTheme = RpTheme.DARK
    var traffic: Boolean = false
    var width: Int = 0
    var height: Int = 0
    var density: Float = 0f
    var fontScale: Float = 1f
    var spare: Bitmap? = null

    fun acquireBuffer(w: Int, h: Int): Bitmap {
        val s = spare
        spare = null
        if (s != null && !s.isRecycled && s.width == w && s.height == h) return s
        if (s != null && !s.isRecycled) s.recycle()
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    }

    fun releaseBuffer(buffer: Bitmap) {
        if (buffer.isRecycled) return
        spare?.let { if (it !== buffer && !it.isRecycled) it.recycle() }
        spare = buffer
    }

    fun install(
        bitmap: Bitmap,
        camera: MapCamera,
        theme: RpTheme,
        traffic: Boolean,
        w: Int,
        h: Int,
        d: Float,
        fontScale: Float,
    ) {
        val old = this.bitmap
        this.bitmap = bitmap
        this.camera = camera
        this.theme = theme
        this.traffic = traffic
        width = w
        height = h
        density = d
        spare?.let { if (it !== old && !it.isRecycled) it.recycle() }
        spare = old
    }
}

private fun cameraJumped(a: MapCamera, b: MapCamera, w: Int, h: Int): Boolean {
    if (abs(a.zoom - b.zoom) > 0.45) return true
    val ws = Projection.worldSize(b.zoom)
    val dx = (Projection.mercX(b.lon) - Projection.mercX(a.lon)) * ws
    val dy = (Projection.mercY(b.lat) - Projection.mercY(a.lat)) * ws
    return abs(dx) > w * 0.35 || abs(dy) > h * 0.35
}

/**
 * Basemap, railway network, station dots and all place labels never change
 * while time is playing. Rendering them into a cached bitmap removes the
 * blocking work from every animation frame.
 */
private fun drawStaticMap(
    c: Canvas,
    m: Model,
    bm: Basemap,
    mp: MapPaths,
    camera: MapCamera,
    C: MapColors,
    traffic: Boolean,
    w: Int,
    h: Int,
    d: Float,
    fontScale: Float,
) {
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG)
    val textFill = Paint(Paint.ANTI_ALIAS_FLAG)
    val textStroke = Paint(Paint.ANTI_ALIAS_FLAG)
    fill.style = Paint.Style.FILL
    stroke.style = Paint.Style.STROKE
    stroke.strokeJoin = Paint.Join.ROUND
    stroke.strokeCap = Paint.Cap.ROUND

    c.drawColor(C.ocean)
    val zoom = camera.zoom
    val ws = Projection.worldSize(zoom)
    val scale = (ws / Projection.PATH_SCALE).toFloat()
    val tx = (w / 2.0 - Projection.mercX(camera.lon) * ws).toFloat()
    val ty = (h / 2.0 - Projection.mercY(camera.lat) * ws).toFloat()

    c.save()
    c.translate(tx, ty)
    c.scale(scale, scale)

    fill.color = C.land
    c.drawPath(mp.land, fill)
    fill.color = C.china
    c.drawPath(mp.provinces, fill)
    fill.color = C.lake
    c.drawPath(mp.lakes, fill)

    stroke.color = C.river
    stroke.strokeWidth = (interpolateStops(doubleArrayOf(3.0, 0.4, 8.0, 1.4), zoom) * d / scale).toFloat()
    c.drawPath(mp.rivers, stroke)

    stroke.color = C.province
    stroke.strokeWidth = (interpolateStops(doubleArrayOf(3.0, 0.5, 8.0, 1.2), zoom) * d / scale).toFloat()
    c.drawPath(mp.provinceLines, stroke)

    stroke.color = C.nation
    stroke.strokeWidth = (interpolateStops(doubleArrayOf(3.0, 0.8, 8.0, 2.0), zoom) * d / scale).toFloat()
    c.drawPath(mp.nation, stroke)
    stroke.strokeWidth = (1.4 * d / scale).toFloat()
    c.drawPath(mp.dash, stroke)

    if (!traffic) {
        for (cls in 0 until 7) {
            stroke.color = C.rail[cls]
            stroke.strokeWidth = (railWidth(cls, zoom) * d / scale).toFloat()
            c.drawPath(mp.railPaths[cls], stroke)
        }
    } else {
        val tp = mp.trafficPaths(m)
        val factors = doubleArrayOf(0.6, 0.7, 1.0, 1.4, 1.9, 2.4)
        val alphas = intArrayOf(115, 153, 204, 230, 230, 242)
        for (cls in 0 until 7) {
            for (bucket in 0 until 6) {
                stroke.color = (alphas[bucket] shl 24) or (C.traffic[bucket] and 0x00ffffff)
                stroke.strokeWidth = (railWidth(cls, zoom) * factors[bucket] * d / scale).toFloat()
                c.drawPath(tp[cls * 6 + bucket], stroke)
            }
        }
    }
    c.restore()

    val grid = CollisionGrid(48f * d)

    if (zoom <= 5.5) {
        for (lab in bm.provinceLabels) {
            val p = Projection.project(camera, w, h, lab.lon.toDouble(), lab.lat.toDouble())
            if (p[0] < -60 || p[0] > w + 60 || p[1] < -30 || p[1] > h + 30) continue
            drawLabel(c, lab.name, p[0].toFloat(), p[1].toFloat(), 13f * d * fontScale, C.provinceLabel, C.ocean, textFill, textStroke, center = true)
            grid.tryAdd(p[0].toFloat() - 30 * d, p[1].toFloat() - 16 * d, p[0].toFloat() + 30 * d, p[1].toFloat() + 6 * d)
        }
    }

    if (zoom < 9.0) {
        for (city in bm.cities) {
            val minZ = when (city.rank) {
                1 -> 3.6
                2 -> 5.0
                3 -> 6.5
                else -> 7.0
            }
            if (zoom < minZ) continue
            val p = Projection.project(camera, w, h, city.lon.toDouble(), city.lat.toDouble())
            if (p[0] < -60 || p[0] > w + 60 || p[1] < -20 || p[1] > h + 20) continue
            val size = when (city.rank) {
                1 -> 13f
                2 -> 12f
                else -> 11f
            } * d * fontScale
            textFill.textSize = size
            val tw = textFill.measureText(city.name).let { if (it > 0) it else city.name.length * size }
            if (!grid.tryAdd(p[0].toFloat() - tw / 2, p[1].toFloat() - size, p[0].toFloat() + tw / 2, p[1].toFloat() + 2 * d)) continue
            drawLabel(c, city.name, p[0].toFloat(), p[1].toFloat(), size, C.city, C.cityHalo, textFill, textStroke, center = true)
        }
    }

    val self = m.stations
    for (s in self) {
        if (s.lon == null || s.lat == null || s.flag == 0) continue
        val tier = m.stationTiers[s.i]
        if (tier == 0) continue
        val minDot = when (tier) {
            1 -> 4.2
            2 -> 5.8
            3 -> 7.3
            else -> 8.8
        }
        if (zoom < minDot) continue
        val p = Projection.project(camera, w, h, s.lon, s.lat)
        if (p[0] < -10 || p[0] > w + 10 || p[1] < -10 || p[1] > h + 10) continue
        val r = when {
            zoom < 5.5 -> when (tier) {
                1 -> 3.8f
                2 -> 2.6f
                3 -> 1.9f
                else -> 1.6f
            }
            zoom < 7.5 -> when (tier) {
                1 -> 9.0f
                2 -> 6.6f
                3 -> 4.7f
                else -> 3.6f
            }
            else -> when (tier) {
                1 -> 8.2f
                2 -> 6.0f
                3 -> 4.4f
                else -> 3.3f
            }
        } * d
        val cx = p[0].toFloat()
        val cy = p[1].toFloat()
        if (s.flag == 2) {
            stroke.color = C.station
            stroke.strokeWidth = 1.2f * d
            c.drawCircle(cx, cy, r, stroke)
        } else {
            fill.color = C.station
            c.drawCircle(cx, cy, r, fill)
            stroke.color = C.stationStroke
            stroke.strokeWidth = 1f * d
            c.drawCircle(cx, cy, r, stroke)
        }
    }

    for (s in self) {
        if (s.lon == null || s.lat == null || s.flag == 0) continue
        val tier = m.stationTiers[s.i]
        if (tier == 0) continue
        val minLabel = when (tier) {
            1 -> 5.4
            2 -> 8.4
            3 -> 9.6
            else -> 11.0
        }
        if (zoom < minLabel) continue
        val p = Projection.project(camera, w, h, s.lon, s.lat)
        if (p[0] < -80 || p[0] > w + 80 || p[1] < -30 || p[1] > h + 30) continue
        val size = (if (tier == 1) 15f else if (tier == 2) 13f else 11.5f) * d * fontScale
        val lift = (when (tier) {
            1 -> 17f
            2 -> 13f
            3 -> 9.5f
            else -> 8f
        }) * d
        val x0 = p[0].toFloat() - s.name.length * size / 2
        val y0 = p[1].toFloat() - lift - size
        if (!grid.tryAdd(x0, y0, x0 + s.name.length * size, y0 + size)) continue
        drawLabel(c, s.name, p[0].toFloat(), p[1].toFloat() - lift, size, C.stationLabel, C.stationHalo, textFill, textStroke, center = true)
    }
}

@Composable
fun MapView(vm: RailwayViewModel, modifier: Modifier = Modifier) {
    val model = vm.model
    val basemap = vm.basemap
    val paths = remember(model, basemap) {
        if (model != null && basemap != null) MapPaths(model, basemap) else null
    }
    val bullet = remember {
        Path().apply {
            moveTo(32f, 2f)
            cubicTo(46f, 16f, 52f, 30f, 52f, 42f)
            arcTo(RectF(12f, 22f, 52f, 62f), 0f, 180f, false)
            cubicTo(12f, 30f, 18f, 16f, 32f, 2f)
            close()
        }
    }
    val fill = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val stroke = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val textFill = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val textStroke = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val staticCache = remember(model, basemap) { StaticMapCache() }
    val bitmapPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val dotPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    }
    val dotBuffers = remember { Array(dev.dariondong.railtrail.data.Model.CLASS_ORDER.size) { FloatArray(40000) } }
    val dotCounts = remember { IntArray(dev.dariondong.railtrail.data.Model.CLASS_ORDER.size) }
    val buildRequest = remember { mutableStateOf(0) }
    val cacheVersion = remember { mutableStateOf(0) }
    val densityValue = LocalDensity.current.density
    val fontScale = vm.fontScale

    LaunchedEffect(vm.fontScale) {
        if (staticCache.bitmap != null) buildRequest.value++
    }

    // Request a background static-map rebuild after the camera has settled.
    LaunchedEffect(vm, model, basemap) {
        snapshotFlow { Triple(vm.camera, vm.theme, vm.traffic) }.collectLatest {
            if (staticCache.bitmap != null) delay(260)
            buildRequest.value++
        }
    }
    // While following a train the camera never settles; refresh once a second.
    LaunchedEffect(vm.follow, vm.playing, vm.mapActive) {
        while (vm.follow && vm.playing && vm.mapActive) {
            delay(1000)
            buildRequest.value++
        }
    }
    // Render the expensive static layer (72k edges + labels) on a background
    // thread. The previous bitmap stays on screen and is transformed until the
    // new one is ready, so gestures no longer pause for rasterisation.
    LaunchedEffect(vm, model, basemap, paths) {
        snapshotFlow { Triple(buildRequest.value, vm.viewportW, vm.viewportH) }.collect { (_, w, h) ->
            if (w <= 0 || h <= 0) return@collect
            val m = model ?: return@collect
            val bm = basemap ?: return@collect
            val mp = paths ?: return@collect
            val cam = vm.camera
            val theme = vm.theme
            val traffic = vm.traffic
            val d = densityValue
            val cache = staticCache
            if (cache.bitmap != null && cache.camera == cam && cache.theme == theme &&
                cache.traffic == traffic && cache.width == w && cache.height == h &&
                cache.density == d && cache.fontScale == fontScale
            ) {
                return@collect
            }
            val colors = if (theme == RpTheme.DARK) DARK_MAP_COLORS else LIGHT_MAP_COLORS
            val buffer = cache.acquireBuffer(w, h)
            var installed = false
            try {
                withContext(Dispatchers.Default) {
                    drawStaticMap(Canvas(buffer), m, bm, mp, cam, colors, traffic, w, h, d, fontScale)
                }
                cache.install(buffer, cam, theme, traffic, w, h, d, fontScale)
                installed = true
                cacheVersion.value++
            } finally {
                if (!installed) cache.releaseBuffer(buffer)
            }
        }
    }

    Canvas(
        modifier
            .clipToBounds()
            .onSizeChanged { vm.onViewport(it.width, it.height) }
            .pointerInput(Unit) {
                detectTapGestures { off ->
                    vm.onMapTap(off.x, off.y, size.width, size.height, 18f * density)
                }
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    vm.onMapGesture(centroid, pan, zoom, size.width, size.height)
                }
            }
    ) {
        val m = vm.model ?: return@Canvas
        val bm = vm.basemap ?: return@Canvas
        val mp = paths ?: return@Canvas
        val camera = vm.camera
        val theme = vm.theme
        val C = if (theme == RpTheme.DARK) DARK_MAP_COLORS else LIGHT_MAP_COLORS
        val zoom = camera.zoom
        val frameVersion = vm.frameVersion
        val routeVersion = vm.routeVersion
        val frame = vm.frame
        val labelsOn = vm.labels
        val traffic = vm.traffic
        val cacheVersionRead = cacheVersion.value
        if (cacheVersionRead < 0) return@Canvas

        val w = size.width
        val h = size.height
        val wInt = w.toInt()
        val hInt = h.toInt()
        if (wInt <= 0 || hInt <= 0) return@Canvas
        val d = density
        val c = drawContext.canvas.nativeCanvas

        fill.style = Paint.Style.FILL
        stroke.style = Paint.Style.STROKE
        stroke.strokeJoin = Paint.Join.ROUND
        stroke.strokeCap = Paint.Cap.ROUND

        c.drawColor(C.ocean)

        val cache = staticCache
        val cached = cache.bitmap
        if (cached != null && cache.width == wInt && cache.height == hInt && !cached.isRecycled) {
            if (cache.camera != camera) {
                val ws0 = Projection.worldSize(cache.camera.zoom)
                val ws1 = Projection.worldSize(zoom)
                val s = (ws1 / ws0).toFloat()
                val tx = ((Projection.mercX(cache.camera.lon) - Projection.mercX(camera.lon)) * ws1 + (w / 2.0) * (1.0 - s)).toFloat()
                val ty = ((Projection.mercY(cache.camera.lat) - Projection.mercY(camera.lat)) * ws1 + (h / 2.0) * (1.0 - s)).toFloat()
                c.save()
                c.translate(tx, ty)
                c.scale(s, s)
                c.drawBitmap(cached, 0f, 0f, bitmapPaint)
                c.restore()
            } else {
                c.drawBitmap(cached, 0f, 0f, bitmapPaint)
            }
        }

        val sel = vm.selectedTrain
        val ws = Projection.worldSize(zoom)
        val self = m.stations

        // ---------------- selected route ----------------
        if (sel != null && vm.routeLons.size >= 2) {
            val rel = (vm.timeMs - dayStartMs(vm.selectedDay)) / 60000.0
            val st = m.state(sel, rel)
            val rl = vm.routeLons
            val rt = vm.routeLats
            val rc = vm.routeCum
            val total = rc[rc.size - 1]
            var frac = when {
                rel <= sel.t0 -> 0.0
                rel >= sel.t1 -> 1.0
                st != null -> {
                    val totalDist = sel.dist[sel.anchors[sel.anchors.size - 1]] - sel.dist[sel.anchors[0]]
                    if (totalDist > 0) (st.d - sel.dist[sel.anchors[0]]) / totalDist else 0.0
                }
                else -> 0.0
            }
            frac = frac.coerceIn(0.0, 1.0)
            val target = frac * total
            var passedIdx = 0
            for (i in rc.indices) {
                if (rc[i] <= target) passedIdx = i else break
            }
            val fullPath = Path()
            for (i in rl.indices) {
                val x = ((Projection.mercX(rl[i]) - Projection.mercX(camera.lon)) * ws + w / 2.0).toFloat()
                val y = ((Projection.mercY(rt[i]) - Projection.mercY(camera.lat)) * ws + h / 2.0).toFloat()
                if (i == 0) fullPath.moveTo(x, y) else fullPath.lineTo(x, y)
            }
            stroke.color = C.routeCasing
            stroke.strokeWidth = interpolateStops(doubleArrayOf(4.0, 6.0, 10.0, 12.0), zoom).toFloat() * d
            c.drawPath(fullPath, stroke)
            stroke.color = C.route
            stroke.strokeWidth = interpolateStops(doubleArrayOf(4.0, 2.0, 10.0, 4.0), zoom).toFloat() * d
            c.drawPath(fullPath, stroke)
            if (passedIdx > 0) {
                val passed = Path()
                for (i in 0..passedIdx) {
                    val x = ((Projection.mercX(rl[i]) - Projection.mercX(camera.lon)) * ws + w / 2.0).toFloat()
                    val y = ((Projection.mercY(rt[i]) - Projection.mercY(camera.lat)) * ws + h / 2.0).toFloat()
                    if (i == 0) passed.moveTo(x, y) else passed.lineTo(x, y)
                }
                if (st != null) {
                    val p = Projection.project(camera, wInt, hInt, st.lon, st.lat)
                    passed.lineTo(p[0].toFloat(), p[1].toFloat())
                }
                stroke.color = C.routePassed
                stroke.strokeWidth = interpolateStops(doubleArrayOf(4.0, 2.0, 10.0, 4.0), zoom).toFloat() * d
                c.drawPath(passed, stroke)
            }
        }

        // ---------------- selected station ring ----------------
        val si = vm.selectedStation
        if (si != null) {
            val s = self[si]
            if (s.lon != null && s.lat != null) {
                val p = Projection.project(camera, wInt, hInt, s.lon, s.lat)
                stroke.color = C.route
                stroke.strokeWidth = 2.5f * d
                c.drawCircle(p[0].toFloat(), p[1].toFloat(), 9f * d, stroke)
            }
        }

        // ---------------- selected route stops ----------------
        if (sel != null) {
            val rel = (vm.timeMs - dayStartMs(vm.selectedDay)) / 60000.0
            val routeGrid = CollisionGrid(48f * d)
            for (k in 0 until sel.n) {
                val s = self[sel.st[k]]
                if (s.lon == null || s.lat == null || sel.dist[k] < 0) continue
                val p = Projection.project(camera, wInt, hInt, s.lon, s.lat)
                val passed = sel.dep[k] < rel
                fill.color = if (passed) C.routePassed else C.route
                val r = interpolateStops(doubleArrayOf(4.0, 2.5, 10.0, 5.0), zoom).toFloat() * d
                c.drawCircle(p[0].toFloat(), p[1].toFloat(), r, fill)
                stroke.color = C.stationStroke
                stroke.strokeWidth = 1.2f * d
                c.drawCircle(p[0].toFloat(), p[1].toFloat(), r, stroke)
                if (zoom >= 6.0) {
                    val timeTxt = if (k == 0) fmtClock(sel.dep[k]) else fmtClock(sel.arr[k])
                    val label = "${s.name} $timeTxt"
                    val size = 11.5f * d * fontScale
                    val x0 = p[0].toFloat() + 8 * d
                    val y0 = p[1].toFloat() - size / 2
                    if (routeGrid.tryAdd(x0, y0, x0 + label.length * size, y0 + size)) {
                        drawLabel(c, label, x0, p[1].toFloat() + size * 0.35f, size, C.stationLabel, C.stationHalo, textFill, textStroke, center = false)
                    }
                }
            }
        }

        // ---------------- trains ----------------
        val useIcons = zoom >= 11.0
        val dotRadius = when {
            zoom < 4.5 -> 2.0f
            zoom < 5.5 -> 2.6f
            zoom < 10.0 -> 2.8f
            else -> 3.2f
        } * d
        if (!useIcons) {
            dotCounts.fill(0)
            for (i in 0 until frame.n) {
                val p = Projection.project(camera, wInt, hInt, frame.lons[i], frame.lats[i])
                val x = p[0].toFloat()
                val y = p[1].toFloat()
                if (x < -20 || x > w + 20 || y < -20 || y > h + 20) continue
                val cls = Model.classIndex(frame.trains[i]!!.cls)
                val n = dotCounts[cls]
                val buf = dotBuffers[cls]
                if (n * 2 + 1 < buf.size) {
                    buf[n * 2] = x
                    buf[n * 2 + 1] = y
                    dotCounts[cls] = n + 1
                }
            }
            val outline = 0.8f * d
            dotPaint.color = C.trainStroke
            dotPaint.strokeWidth = 2f * (dotRadius + outline)
            for (cls in 0 until 10) {
                val n = dotCounts[cls]
                if (n > 0) c.drawPoints(dotBuffers[cls], 0, n * 2, dotPaint)
            }
            for (cls in 0 until 10) {
                val n = dotCounts[cls]
                if (n > 0) {
                    dotPaint.color = trainColor(Model.CLASS_ORDER[cls], theme)
                    dotPaint.strokeWidth = 2f * dotRadius
                    c.drawPoints(dotBuffers[cls], 0, n * 2, dotPaint)
                }
            }
        } else {
            val iconSize = when {
                zoom < 13 -> 19f
                else -> 23f
            } * d
            for (i in 0 until frame.n) {
                val p = Projection.project(camera, wInt, hInt, frame.lons[i], frame.lats[i])
                val x = p[0].toFloat()
                val y = p[1].toFloat()
                if (x < -20 || x > w + 20 || y < -20 || y > h + 20) continue
                val color = trainColor(frame.trains[i]!!.cls, theme)
                c.save()
                c.translate(x, y)
                c.rotate(frame.bearings[i].toFloat())
                val sc = iconSize / 64f
                c.scale(sc, sc)
                c.translate(-32f, -36f)
                fill.color = color
                c.drawPath(bullet, fill)
                stroke.color = C.trainStroke
                stroke.strokeWidth = max(1.0f, 1.4f * d / sc)
                c.drawPath(bullet, stroke)
                c.restore()
            }
        }

        // ---------------- train labels ----------------
        if (labelsOn && zoom >= 10.0) {
            val labelGrid = CollisionGrid(64f * d)
            val cands = ArrayList<Int>()
            for (i in 0 until frame.n) {
                val p = Projection.project(camera, wInt, hInt, frame.lons[i], frame.lats[i])
                if (p[0] < 0 || p[0] > w || p[1] < 0 || p[1] > h) continue
                if (sel != null && frame.trains[i] === sel) continue
                cands.add(i)
            }
            cands.sortByDescending { LABEL_PRIORITY[frame.trains[it]!!.cls] ?: 0 }
            var count = 0
            for (i in cands) {
                val t = frame.trains[i]!!
                val p = Projection.project(camera, wInt, hInt, frame.lons[i], frame.lats[i])
                val x0 = p[0].toFloat() + 11 * d
                val y0 = p[1].toFloat() - 8 * d
                textFill.textSize = 11.5f * d * fontScale
                val tw = textFill.measureText(t.code)
                val width = if (tw > 0) tw else t.code.length * 7.4f * d
                val x1 = x0 + width + 4 * d
                val y1 = p[1].toFloat() + 8 * d
                if (!labelGrid.tryAdd(x0 - 10 * d, y0, x1, y1)) continue
                drawLabel(c, t.code, x0, p[1].toFloat() + 4 * d, 11.5f * d * fontScale, C.labelColor, C.labelHalo, textFill, textStroke, center = false, bold = true)
                count++
                if (count >= 250) break
            }
        }

        // ---------------- selected train ring ----------------
        if (sel != null) {
            val rel = (vm.timeMs - dayStartMs(vm.selectedDay)) / 60000.0
            val st = m.state(sel, rel)
            if (st != null) {
                val p = Projection.project(camera, wInt, hInt, st.lon, st.lat)
                val pulse = (frameVersion % 30) / 30f
                val r = (11f + 7f * pulse) * d
                val col = trainColor(sel.cls, theme)
                stroke.color = ((255 * (1 - pulse * 0.8f)).toInt() shl 24) or (col and 0x00ffffff)
                stroke.strokeWidth = 2.5f * d
                c.drawCircle(p[0].toFloat(), p[1].toFloat(), r, stroke)
                drawLabel(c, sel.code, p[0].toFloat(), p[1].toFloat() - 20 * d, 14f * d * fontScale, C.labelColor, C.labelHalo, textFill, textStroke, center = true, bold = true)
            }
        }

        // Snapshot reads that must invalidate a draw even when no train is selected.
        if (routeVersion == -1) return@Canvas
        if (frameVersion == -1) return@Canvas
    }
}

private fun fmtClock(min: Int): String = dev.dariondong.railtrail.util.fmtClock(min.toDouble(), false)

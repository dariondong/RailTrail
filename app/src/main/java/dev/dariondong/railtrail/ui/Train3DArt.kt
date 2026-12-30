package dev.dariondong.railtrail.ui

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3D illustrated train artwork drawn purely with Compose Canvas / DrawScope.
 *
 * - Car classes:
 *   G = CR400AF Fuxing style (sleek silver body, red ribbon livery, pointed nose, wrap-around cab glass)
 *   D = CRH style EMU (rounder nose, blue waist stripe)
 *   C = intercity EMU (shorter body, pink belt, larger black visor mask)
 *   S = suburban / commuter (boxy profile, teal livery, four pairs of wide doors)
 *   Z / T / K / Y / L / O / other = electric locomotive (HXD style, pantographs, wipers, louvers)
 *       hauling a passenger coach with gangway bellows.
 * - Fixed front 3/4 camera, nose pointing left; auto-fits into any canvas size without clipping.
 * - Transparent background: draws only train, rails, sleepers and soft shadows.
 * - Static drawing (no animation loops, randomness, bitmaps or 3D engine dependencies).
 * - Shows `code` as perspective-mapped body livery lettering only when non-blank.
 */
@Composable
fun Train3DArt(
    cls: Char,
    theme: RpTheme,
    ui: UiColors,
    modifier: Modifier = Modifier,
    code: String? = null,
) {
    val normCls = cls.uppercaseChar()
    val cars = remember(normCls) { buildCars(normCls) }
    Canvas(modifier = modifier) {
        drawTrainScene(cars, theme, ui, code)
    }
}

/** Renders the same 3D train scene into an Android bitmap for the share card. */
fun renderTrain3DBitmap(
    cls: Char,
    theme: RpTheme,
    ui: UiColors,
    width: Int,
    height: Int,
    code: String? = null,
): android.graphics.Bitmap {
    val image = ImageBitmap(width, height)
    val canvas = androidx.compose.ui.graphics.Canvas(image)
    CanvasDrawScope().draw(
        density = Density(1f),
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = androidx.compose.ui.geometry.Size(width.toFloat(), height.toFloat()),
    ) {
        drawTrainScene(buildCars(cls.uppercaseChar()), theme, ui, code)
    }
    return image.asAndroidBitmap()
}

// ---------------------------------------------------------------------------
// Small math helpers
// ---------------------------------------------------------------------------

private class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    fun dot(o: V3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: V3): V3 = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun len(): Float = sqrt(x * x + y * y + z * z)
    fun unit(): V3 {
        val l = len()
        return if (l > 1e-6f) V3(x / l, y / l, z / l) else V3(0f, 1f, 0f)
    }
}

private class Rgb(val r: Float, val g: Float, val b: Float) {
    fun mix(o: Rgb, t: Float): Rgb {
        val k = t.coerceIn(0f, 1f)
        return Rgb(r + (o.r - r) * k, g + (o.g - g) * k, b + (o.b - b) * k)
    }

    fun scale(k: Float): Rgb = Rgb(r * k, g * k, b * k)
    fun c(a: Float = 1f): Color = Color(
        r.coerceIn(0f, 1f),
        g.coerceIn(0f, 1f),
        b.coerceIn(0f, 1f),
        a.coerceIn(0f, 1f),
    )

    companion object {
        fun hex(v: Long): Rgb = Rgb(
            ((v shr 16) and 0xFF) / 255f,
            ((v shr 8) and 0xFF) / 255f,
            (v and 0xFF) / 255f,
        )
    }
}

private fun c8(v: Long): Color = Color((v and 0xFFFFFFFFL).toInt())

private fun clamp01(v: Float): Float = if (v < 0f) 0f else if (v > 1f) 1f else v
private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
private fun smooth(t: Float): Float {
    val x = clamp01(t)
    return x * x * (3f - 2f * x)
}

// ---------------------------------------------------------------------------
// Camera & projection
// ---------------------------------------------------------------------------

private class Camera(val target: V3, val distance: Float, val focal: Float) {
    val forward: V3 = V3(0.595f, -0.255f, -0.765f).unit()
    val camPos: V3 = target - forward * distance
    val right: V3 = forward.cross(V3(0f, 1f, 0f)).unit()
    val up: V3 = right.cross(forward).unit()

    // raw normalized camera coords (u right, v up)
    fun raw(p: V3): Pair<Float, Float> {
        val rel = p - camPos
        val d = rel.dot(forward)
        val u = rel.dot(right) / max(d, 0.1f) * focal
        val v = rel.dot(up) / max(d, 0.1f) * focal
        return Pair(u, v)
    }

    fun depth(p: V3): Float = (p - camPos).dot(forward)

}

private class Projector(
    private val cam: Camera,
    private val scale: Float,
    private val ox: Float,
    private val oy: Float,
) {
    fun p(x: Float, y: Float, z: Float): Offset {
        val (u, v) = cam.raw(V3(x, y, z))
        return Offset(u * scale + ox, -v * scale + oy)
    }

    fun p(v: V3): Offset = p(v.x, v.y, v.z)

    // screen pixels per meter at roughly a given world point
    fun pxPerMeter(p: V3): Float {
        val (u1, v1) = cam.raw(p + V3(0f, 0.5f, 0f))
        val (u0, v0) = cam.raw(p)
        return hypot(((u1 - u0) * scale).toDouble(), ((v1 - v0) * scale).toDouble()).toFloat() * 2f
    }
}

// ---------------------------------------------------------------------------
// Face / line primitives collected per car for painter's algorithm
// ---------------------------------------------------------------------------

private class Poly3D(
    val pts: List<V3>,
    val color: Rgb,
    val normal: V3,
    val gloss: Float = 0.35f,
    val alpha: Float = 1f,
) {
    val center: V3 = pts.fold(V3(0f, 0f, 0f)) { a, b -> a + b } * (1f / pts.size)
}

private class Line3D(
    val a: V3,
    val b: V3,
    val widthM: Float,
    val color: Rgb,
    val alpha: Float = 1f,
)

private class Box3D(val x0: Float, val x1: Float, val y0: Float, val y1: Float, val z0: Float, val z1: Float) {
    fun faces(color: Rgb, gloss: Float = 0.2f): List<Poly3D> {
        val p = listOf(
            V3(x0, y0, z0), V3(x1, y0, z0), V3(x1, y1, z0), V3(x0, y1, z0),
            V3(x0, y0, z1), V3(x1, y0, z1), V3(x1, y1, z1), V3(x0, y1, z1),
        )
        val defs = listOf(
            intArrayOf(4, 5, 6, 7) to color,
            intArrayOf(1, 0, 3, 2) to color,
            intArrayOf(3, 2, 6, 7) to color.mix(Rgb(1f, 1f, 1f), 0.10f),
            intArrayOf(0, 1, 5, 4) to color,
            intArrayOf(5, 1, 2, 6) to color,
            intArrayOf(0, 4, 7, 3) to color,
        )
        return defs.map { (idx, c) ->
            val pts = idx.map { p[it] }
            val n = (pts[1] - pts[0]).cross(pts[3] - pts[0]).unit()
            val nOut = if (n.dot(pts[0] - V3((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2)) < 0) n * -1f else n
            Poly3D(pts, c, nOut, gloss)
        }
    }
}

private class CylZ(val cx: Float, val cy: Float, val z0: Float, val z1: Float, val r: Float, val n: Int = 18) {
    fun faces(color: Rgb, sideColor: Rgb): List<Poly3D> {
        val out = ArrayList<Poly3D>()
        val outer = ArrayList<V3>()
        val inner = ArrayList<V3>()
        for (i in 0 until n) {
            val a = (2.0 * PI * i / n).toFloat()
            outer.add(V3(cx + r * cos(a), cy + r * sin(a), z1))
            inner.add(V3(cx + r * cos(a), cy + r * sin(a), z0))
        }
        for (i in 0 until n) {
            val j = (i + 1) % n
            val pts = listOf(outer[i], outer[j], inner[j], inner[i])
            val mid = (outer[i] + outer[j]) * 0.5f - V3(cx, cy, (z0 + z1) * 0.5f)
            out.add(Poly3D(pts, sideColor, mid.unit(), 0.3f))
        }
        out.add(Poly3D(outer, color, V3(0f, 0f, 1f), 0.45f))
        out.add(Poly3D(inner.reversed(), color.scale(0.85f), V3(0f, 0f, -1f), 0.3f))
        return out
    }
}

// ---------------------------------------------------------------------------
// Train section profiles
// ---------------------------------------------------------------------------

private class SectionStyle(val square: Float) {
    // 24 control points, clockwise starting at roof centre -> near side (+Z) -> floor -> far side
    private val rounded = floatArrayOf(
        0.00f, 1.000f, 0.45f, 0.994f, 0.78f, 0.970f, 0.93f, 0.920f, 0.99f, 0.845f,
        1.00f, 0.775f, 1.005f, 0.500f, 1.00f, 0.435f, 0.995f, 0.250f, 0.985f, 0.130f,
        0.93f, 0.040f, 0.78f, 0.000f, 0.00f, 0.000f,
        -0.78f, 0.000f, -0.93f, 0.040f, -0.985f, 0.130f, -0.995f, 0.250f, -1.00f, 0.435f,
        -1.005f, 0.500f, -1.00f, 0.775f, -0.99f, 0.845f, -0.93f, 0.920f, -0.78f, 0.970f,
        -0.45f, 0.994f,
    )

    private val boxy = floatArrayOf(
        0.00f, 1.00f, 0.56f, 0.998f, 0.86f, 0.990f, 0.965f, 0.966f, 0.995f, 0.915f,
        1.00f, 0.800f, 1.00f, 0.500f, 1.00f, 0.435f, 1.00f, 0.250f, 0.995f, 0.085f,
        0.96f, 0.020f, 0.88f, 0.000f, 0.00f, 0.000f,
        -0.88f, 0.000f, -0.96f, 0.020f, -0.995f, 0.085f, -1.00f, 0.250f, -1.00f, 0.435f,
        -1.00f, 0.500f, -1.00f, 0.800f, -0.995f, 0.915f, -0.965f, 0.966f, -0.86f, 0.990f,
        -0.56f, 0.998f,
    )

    // Catmull-Rom on control point index (float). Control points use original order 0..23.
    fun point(yBot: Float, yTop: Float, halfW: Float, ringPos: Float): V3 {
        // ringPos: 0 = floor centre, 12 = near lower side, 14 = near window top, 24 = roof centre, 34 = far window top, 48 = floor centre
        val cpFloat = 12f - ringPos * 0.5f
        val k0 = floor(cpFloat).toInt()
        val t = cpFloat - k0
        val p0 = cp(k0 - 1)
        val p1 = cp(k0)
        val p2 = cp(k0 + 1)
        val p3 = cp(k0 + 2)
        val t2 = t * t
        val t3 = t2 * t
        fun cr(a: Float, b: Float, c: Float, d: Float): Float =
            0.5f * ((2f * b) + (-a + c) * t + (2f * a - 5f * b + 4f * c - d) * t2 + (-a + 3f * b - 3f * c + d) * t3)
        val zf = cr(p0[0], p1[0], p2[0], p3[0])
        val yf = cr(p0[1], p1[1], p2[1], p3[1])
        return V3(0f, yBot + (yTop - yBot) * yf, zf * halfW)
    }

    private fun cp(idx: Int): FloatArray {
        val i = ((idx % 24) + 24) % 24
        val r0 = rounded[i * 2]
        val r1 = rounded[i * 2 + 1]
        if (square <= 0f) return floatArrayOf(r0, r1)
        val b0 = boxy[i * 2]
        val b1 = boxy[i * 2 + 1]
        return floatArrayOf(lerp(r0, b0, square), lerp(r1, b1, square))
    }
}

// ---------------------------------------------------------------------------
// Car / locomotive model description
// ---------------------------------------------------------------------------

private class CarSpec(
    val kind: Char, // G, D, C, S, L (loco), P (passenger coach)
    val x0: Float,
    val length: Float,
    val noseLen: Float,
    val yBot: Float,
    val yTop: Float,
    val halfW: Float,
    val square: Float,
    val bodyColor: Rgb,
    val roofColor: Rgb,
    val skirtColor: Rgb,
    val accent: Rgb,
    val accent2: Rgb,
) {
    val style = SectionStyle(square)

    // returns yBot, yTop, halfW at local x (0 = very front of this car)
    fun profile(lx: Float): Triple<Float, Float, Float> {
        val L = noseLen
        if (lx >= L || noseLen < 0.01f) {
            val t = clamp01((lx - L) / 0.6f)
            return Triple(yBot, yTop - (1f - t) * 0.01f, halfW)
        }
        val t = clamp01(lx / L)
        val s = sin(t * PI.toFloat() * 0.5f)
        return when (kind) {
            'G' -> Triple(
                yBot + 0.46f * (1f - s.pow(0.62f)),
                1.96f + (yTop - 1.96f) * s.pow(1.28f),
                halfW * (0.13f + 0.87f * s.pow(0.78f)),
            )
            'D' -> Triple(
                yBot + 0.34f * (1f - s.pow(0.65f)),
                2.22f + (yTop - 2.22f) * s.pow(0.95f),
                halfW * (0.22f + 0.78f * s.pow(0.58f)),
            )
            'C' -> Triple(
                yBot + 0.24f * (1f - s.pow(0.7f)),
                2.34f + (yTop - 2.34f) * s.pow(1.12f),
                halfW * (0.27f + 0.73f * s.pow(0.55f)),
            )
            'S' -> {
                val e = smooth((t / 0.72f).coerceIn(0f, 1f))
                Triple(
                    yBot + 0.08f * (1f - e),
                    lerp(3.66f, yTop, smooth(t / 0.85f)),
                    halfW * lerp(0.88f, 1f, smooth(t / 0.6f)),
                )
            }
            'L' -> {
                val e = smooth((t / 0.85f).coerceIn(0f, 1f))
                Triple(yBot, lerp(yTop - 0.12f, yTop, e), halfW * lerp(0.93f, 1f, e))
            }
            else -> Triple(yBot, yTop, halfW)
        }
    }

    fun surf(lx: Float, ringPos: Float): V3 {
        val (yb, yt, hw) = profile(lx.coerceIn(0f, length))
        val p = style.point(yb, yt, hw, ringPos)
        return V3(x0 + lx, p.y, p.z)
    }

    fun normalAt(lx: Float, ringPos: Float): V3 {
        val e = 0.04f
        val dx = surf((lx + e).coerceAtMost(length), ringPos) - surf((lx - e).coerceAtLeast(0f), ringPos)
        val ds = surf(lx, ringPos + 0.35f) - surf(lx, ringPos - 0.35f)
        var n = ds.cross(dx).unit()
        val c = surf(lx, ringPos)
        val axis = V3(c.x, (profile(lx).second + profile(lx).first) * 0.5f, 0f)
        if (n.dot(c - axis) < 0f) n = n * -1f
        return n
    }

    val cachedStations: List<Float> by lazy { computeStations() }
    fun stations(): List<Float> = cachedStations

    private fun computeStations(): List<Float> {
        val list = ArrayList<Float>()
        val noseSteps = when (kind) {
            'G' -> 32
            'D' -> 28
            'C' -> 26
            'S' -> 5
            'L' -> 5
            else -> 4
        }
        for (i in 0..noseSteps) {
            val t = i.toFloat() / noseSteps
            // cosine spacing packs vertices near nose tip
            val u = (1f - cos(PI.toFloat() * t)) * 0.5f
            list.add(noseLen * lerp(t * 0.35f, u, 0.65f))
        }
        val rest = max(length - noseLen, 0f)
        val bodySteps = 2
        for (i in 1..bodySteps) list.add(noseLen + rest * i / bodySteps)
        return list
    }
}

private class SceneTheme(
    val dark: Boolean,
    val keyLight: V3 = V3(-0.38f, 0.80f, 0.46f).unit(),
    val viewDir: V3 = V3(-0.595f, 0.255f, 0.765f).unit(),
)

private fun shade(c: Rgb, n: V3, st: SceneTheme, gloss: Float = 0.35f): Rgb {
    val diff = max(0f, n.dot(st.keyLight))
    val sky = max(0f, n.y)
    val fill = max(0f, n.dot(V3(0.55f, 0.30f, 0.78f).unit()))
    val k = 0.58f + 0.38f * diff + 0.13f * sky + 0.10f * fill
    val base = c.scale(k)
    val amb = base.mix(Rgb(0.32f, 0.38f, 0.48f), 0.08f * (1f - diff))
    val h = (st.keyLight + st.viewDir).unit()
    val spec = max(0f, n.dot(h)).pow(30f) * gloss * 0.50f
    return amb.mix(Rgb(1f, 1f, 1f), spec.coerceIn(0f, 0.6f))
}

// ---------------------------------------------------------------------------
// Mesh & poly helper builders
// ---------------------------------------------------------------------------

private fun carShellPolys(car: CarSpec, st: SceneTheme, cam: Camera): List<Poly3D> {
    val xs = car.stations()
    val nRing = 48
    val out = ArrayList<Poly3D>()
    val rings = xs.map { lx ->
        (0 until nRing).map { j -> car.surf(lx, j.toFloat()) }
    }
    for (i in 0 until rings.size - 1) {
        val r0 = rings[i]
        val r1 = rings[i + 1]
        val lx = (xs[i] + xs[i + 1]) * 0.5f
        for (j in 0 until nRing) {
            val jn = (j + 1) % nRing
            val a = r0[j]
            val b = r0[jn]
            val c = r1[jn]
            val d = r1[j]
            val center = (a + b + c + d) * 0.25f
            val n = car.normalAt(lx, j + 0.5f)
            // cap tiny nose tip face handling: skip degenerate
            if ((b - a).len() < 1e-4f && (d - a).len() < 1e-4f) continue
            val toCam = cam.camPos - center
            if (n.dot(toCam) <= 0f) continue
            val pts = listOf(a, b, c, d)
            val base = baseBodyColor(car, center.y)
            val gloss = when (car.kind) {
                'L', 'P' -> 0.18f
                else -> 0.42f
            }
            out.add(Poly3D(pts, shade(base, n, st, gloss), n, gloss, 1f))
        }
    }
    // front nose cap / rear end cap polygons (fan from centroid)
    val frontRing = rings.first()
    addCapPolys(car, frontRing, true, cam, out)
    val rearRing = rings.last()
    addCapPolys(car, rearRing, false, cam, out)
    return out
}

private fun addCapPolys(
    car: CarSpec,
    ring: List<V3>,
    isFront: Boolean,
    cam: Camera,
    out: MutableList<Poly3D>,
) {
    val nrm = if (isFront) V3(-1f, 0f, 0f) else V3(1f, 0f, 0f)
    val center = ring.fold(V3(0f, 0f, 0f)) { a, b -> a + b } * (1f / ring.size)
    if (nrm.dot(cam.camPos - center) <= 0f) return
    // Draw cap as one closed polygon (via Poly3D with all ring points) to avoid seam lines
    out.add(Poly3D(ring, frontCapColor(car, center.y, isFront), nrm, 0.2f))
}

private fun frontCapColor(car: CarSpec, y: Float, isFront: Boolean): Rgb {
    if (!isFront) {
        return when (car.kind) {
            'P' -> car.bodyColor.scale(0.85f)
            else -> car.bodyColor
        }
    }
    return when (car.kind) {
        'L' -> when {
            y > 3.62f -> car.roofColor
            y > 2.72f -> Rgb.hex(0x1B2027)
            y < 1.50f -> car.skirtColor
            else -> car.bodyColor
        }
        'S' -> when {
            y > 3.56f -> car.roofColor
            y > 2.42f && y < 3.30f -> Rgb.hex(0x182129)
            else -> car.accent
        }
        'C' -> when {
            y > 3.55f -> car.roofColor
            y > 2.52f && y < 3.32f -> Rgb.hex(0x151D26)
            y > 2.22f && y <= 2.52f -> car.accent
            y < 1.45f -> car.skirtColor
            else -> car.bodyColor
        }
        'D' -> when {
            y > 2.60f && y < 3.35f -> Rgb.hex(0x1A2634)
            y >= 2.22f && y <= 2.60f -> car.accent
            y < 1.45f -> car.skirtColor
            else -> car.bodyColor
        }
        else -> when { // G
            y > 2.58f && y < 3.25f -> Rgb.hex(0x18222E)
            y >= 2.30f && y <= 2.58f -> car.accent
            y < 1.50f -> car.skirtColor
            else -> car.bodyColor
        }
    }
}

private fun baseBodyColor(car: CarSpec, y: Float): Rgb {
    return when (car.kind) {
        'L' -> when {
            y > 3.66f -> car.roofColor
            y < 1.48f -> car.skirtColor
            y in 2.08f..2.34f -> car.accent2
            else -> car.bodyColor
        }
        'P' -> when {
            y > 3.64f -> car.roofColor
            y < 1.45f -> car.skirtColor
            y in 2.22f..2.46f -> car.accent
            else -> car.bodyColor
        }
        'S' -> when {
            y > 3.70f -> car.roofColor
            y < 1.42f -> car.skirtColor
            else -> car.bodyColor
        }
        else -> when {
            y > car.yTop - 0.06f -> car.roofColor
            y < 1.42f -> car.skirtColor
            else -> car.bodyColor
        }
    }
}

private fun polyPath(pts: List<Offset>): Path {
    val p = Path()
    if (pts.isEmpty()) return p
    p.moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) p.lineTo(pts[i].x, pts[i].y)
    p.close()
    return p
}

// Curved surface patch path (x0..x1 local, ring s0..s1)
private fun patchPath(
    pr: Projector,
    car: CarSpec,
    x0: Float,
    x1: Float,
    s0: Float,
    s1: Float,
    nx: Int = 20,
    ns: Int = 4,
): Path {
    val pts = ArrayList<Offset>()
    for (i in 0 until nx) {
        val t = i / (nx - 1).toFloat()
        val p = car.surf(lerp(x0, x1, t), s0)
        pts.add(pr.p(p))
    }
    for (i in 0 until ns) {
        val t = i / (ns - 1).toFloat()
        val p = car.surf(x1, lerp(s0, s1, t))
        pts.add(pr.p(p))
    }
    for (i in 0 until nx) {
        val t = 1f - i / (nx - 1).toFloat()
        val p = car.surf(lerp(x0, x1, t), s1)
        pts.add(pr.p(p))
    }
    for (i in 0 until ns) {
        val t = 1f - i / (ns - 1).toFloat()
        val p = car.surf(x0, lerp(s0, s1, t))
        pts.add(pr.p(p))
    }
    return polyPath(pts)
}

private fun pathFromWorld(pr: Projector, pts: List<V3>): Path = polyPath(pts.map { pr.p(it) })

private fun ellipsePath(pr: Projector, cx: Float, cy: Float, cz: Float, rx: Float, rz: Float, n: Int = 56): Path {
    val pts = ArrayList<Offset>(n)
    for (i in 0 until n) {
        val a = (2.0 * PI * i / n).toFloat()
        pts.add(pr.p(cx + rx * cos(a), cy, cz + rz * sin(a)))
    }
    return polyPath(pts)
}

// ---------------------------------------------------------------------------
// Main entry (internal for testability)
// ---------------------------------------------------------------------------

private fun buildCars(cls: Char): List<CarSpec> {
    val cars = ArrayList<CarSpec>()
    when (cls) {
        'X', 'T', 'K' -> {
            val accent = when (cls) {
                'X' -> Rgb.hex(0x7C3AED)
                'T' -> Rgb.hex(0xC79B00)
                else -> Rgb.hex(0x2E9B31)
            }
            cars.add(
                CarSpec('G', 0f, 22.2f, 4.35f, 1.15f, 3.92f, 1.66f, 0f,
                    Rgb.hex(0xEEF2F6), Rgb.hex(0xD9E0E8), Rgb.hex(0x2E3743),
                    accent, accent)
            )
        }
        'G' -> cars.add(
            CarSpec('G', 0f, 22.2f, 4.35f, 1.15f, 3.92f, 1.66f, 0f,
                Rgb.hex(0xEEF2F6), Rgb.hex(0xD9E0E8), Rgb.hex(0x2E3743),
                Rgb.hex(0xCE1824), Rgb.hex(0xCE1824))
        )
        'D' -> cars.add(
            CarSpec('D', 0f, 21.4f, 3.10f, 1.15f, 3.90f, 1.66f, 0f,
                Rgb.hex(0xF2F5F8), Rgb.hex(0xDDE4EC), Rgb.hex(0x303D4C),
                Rgb.hex(0x1A5DB8), Rgb.hex(0x3B86D6))
        )
        'C' -> cars.add(
            CarSpec('C', 0f, 15.8f, 2.45f, 1.15f, 3.86f, 1.65f, 0f,
                Rgb.hex(0xF1F3F6), Rgb.hex(0xDFE4EA), Rgb.hex(0x2E3440),
                Rgb.hex(0xEC4786), Rgb.hex(0xF58BB0))
        )
        'S' -> cars.add(
            CarSpec('S', 0f, 18.6f, 1.35f, 1.15f, 3.88f, 1.68f, 1f,
                Rgb.hex(0xEDF4F3), Rgb.hex(0xD7E5E3), Rgb.hex(0x26383B),
                Rgb.hex(0x0E9F93), Rgb.hex(0x3CC4B8))
        )
        else -> {
            val locoLen = 14.0f
            cars.add(
                CarSpec('L', 0f, locoLen, 0.85f, 1.18f, 3.92f, 1.66f, 0.94f,
                    Rgb.hex(0xCC232D), Rgb.hex(0x3D434B), Rgb.hex(0x20252C),
                    Rgb.hex(0xCC232D), Rgb.hex(0xF3EEE2))
            )
            val coachX0 = locoLen + 0.46f
            cars.add(
                CarSpec('P', coachX0, 16.2f, 0.35f, 1.15f, 3.90f, 1.66f, 0.2f,
                    Rgb.hex(0x245B42), Rgb.hex(0x7D848E), Rgb.hex(0x1D2E26),
                    Rgb.hex(0xE7C14B), Rgb.hex(0xE7C14B))
            )
        }
    }
    return cars
}

private fun DrawScope.drawTrainScene(cars: List<CarSpec>, theme: RpTheme, ui: UiColors, code: String?) {
    val dark = theme == RpTheme.DARK
    val st = SceneTheme(dark)
    val uiRailTint: Color = ui.border

    val totalLen = cars.last().x0 + cars.last().length
    val cam = Camera(V3(totalLen * 0.45f, 2.1f, 0f), 115f, 110f)

    // Compute fit bounds from projected key points so nothing is ever clipped.
    val fitPts = ArrayList<Pair<Float, Float>>()
    for (car in cars) {
        val xs = listOf(0f, car.length * 0.15f, car.length * 0.5f, car.length)
        for (lx in xs) {
            val (yb, yt, hw) = car.profile(lx)
            for (yy in listOf(yb - 0.3f, yt)) {
                for (zz in listOf(-hw - 0.4f, hw + 0.4f)) {
                    fitPts.add(cam.raw(V3(car.x0 + lx, yy, zz)))
                }
            }
        }
        fitPts.add(cam.raw(V3(car.x0 + car.length * 0.65f, 5.65f, 0f)))
    }
    for (x in listOf(-3.0f, totalLen + 3.4f)) {
        for (z in listOf(-1.45f, 1.45f)) fitPts.add(cam.raw(V3(x, 0f, z)))
    }
    fitPts.add(cam.raw(V3(totalLen * 0.5f, -0.5f, 1.8f)))
    val uMin = fitPts.minOf { it.first }
    val uMax = fitPts.maxOf { it.first }
    val vMin = fitPts.minOf { it.second }
    val vMax = fitPts.maxOf { it.second }
    val du = (uMax - uMin).coerceAtLeast(0.001f)
    val dv = (vMax - vMin).coerceAtLeast(0.001f)
    val w = size.width
    val h = size.height
    val scale = min(w / (du * 1.10f), h / (dv * 1.20f))
    val ox = w * 0.5f - (uMin + uMax) * 0.5f * scale
    val oy = h * 0.51f + (vMin + vMax) * 0.5f * scale
    val pr = Projector(cam, scale, ox, oy)

    // ---------------- 1. Track: sleepers, ground shadow, rails ----------------
    val railStart = -2.5f
    val railEnd = totalLen + 2.8f
    var sx = railStart + 0.4f
    while (sx < railEnd) {
        val fade = 1f - 0.30f * clamp01(sx / railEnd)
        // draw sleeper top + near side explicitly with muted tint
        val topPts = listOf(
            pr.p(V3(sx - 0.115f, 0.16f, -1.34f)), pr.p(V3(sx + 0.115f, 0.16f, -1.34f)),
            pr.p(V3(sx + 0.115f, 0.16f, 1.34f)), pr.p(V3(sx - 0.115f, 0.16f, 1.34f)),
        )
        val nearPts = listOf(
            pr.p(V3(sx - 0.115f, 0.16f, 1.34f)), pr.p(V3(sx + 0.115f, 0.16f, 1.34f)),
            pr.p(V3(sx + 0.115f, 0.01f, 1.34f)), pr.p(V3(sx - 0.115f, 0.01f, 1.34f)),
        )
        val sleeperTop = if (dark) Rgb.hex(0x6E6D6B) else Rgb.hex(0x9B978E)
        val sleeperSide = if (dark) Rgb.hex(0x3F4043) else Rgb.hex(0x6E6B65)
        drawPath(polyPath(nearPts), sleeperSide.c(0.95f * fade))
        drawPath(polyPath(topPts), Brush.linearGradient(listOf(sleeperTop.c(0.95f * fade), uiRailTint.copy(alpha = 0.14f * fade)), start = topPts[0], end = topPts[2]))
        sx += 0.68f
    }

    // soft multi-layer ground shadows (concentric world ellipses, crisp falloff)
    val shadowLayers = 14
    for (i in 0 until shadowLayers) {
        val t = i / (shadowLayers - 1).toFloat() // outer -> inner
        val rx = lerp(totalLen * 0.56f + 2.6f, totalLen * 0.48f, t)
        val rz = lerp(2.35f, 0.85f, t)
        val a = (0.026f + 0.030f * t) * (if (dark) 1.45f else 1f)
        drawPath(ellipsePath(pr, totalLen * 0.5f, 0.005f, 0.12f, rx, rz), Color(0f, 0f, 0f, a))
    }

    // steel rails: head bright metallic top + darker web side
    for (zc in listOf(0.75f, -0.75f)) {
        val top = listOf(
            pr.p(V3(railStart, 0.20f, zc - 0.036f)), pr.p(V3(railEnd, 0.20f, zc - 0.036f)),
            pr.p(V3(railEnd, 0.20f, zc + 0.036f)), pr.p(V3(railStart, 0.20f, zc + 0.036f)),
        )
        val side = listOf(
            pr.p(V3(railStart, 0.20f, zc + 0.036f)), pr.p(V3(railEnd, 0.20f, zc + 0.036f)),
            pr.p(V3(railEnd, 0.04f, zc + 0.036f)), pr.p(V3(railStart, 0.04f, zc + 0.036f)),
        )
        val foot = listOf(
            pr.p(V3(railStart, 0.05f, zc + 0.08f)), pr.p(V3(railEnd, 0.05f, zc + 0.08f)),
            pr.p(V3(railEnd, 0.03f, zc + 0.01f)), pr.p(V3(railStart, 0.03f, zc + 0.01f)),
        )
        drawPath(polyPath(foot), c8(0xFF22272E))
        drawPath(polyPath(side), c8(0xFF3B434D))
        val pA = pr.p(V3(railStart, 0.2f, zc))
        val pB = pr.p(V3(railEnd, 0.2f, zc))
        drawPath(
            polyPath(top),
            Brush.linearGradient(
                listOf(c8(0xFFB7C1CD), c8(0xFFF2F6FA), c8(0xFF8D99A8)),
                start = Offset(pA.x, pA.y - 3f),
                end = Offset(pB.x, pB.y + 3f),
            ),
        )
    }

    // ---------------- 2. Cars rendered back-to-front ----------------
    // Gangway bellows between loco and coach (drawn before loco shell so loco overlaps it)
    val sortedCars = cars.sortedByDescending { it.x0 }
    for (car in sortedCars) {
        // gangway connection to the car in front (smaller x0)
        if (car.x0 > 0.1f) {
            val gapX1 = car.x0 + 0.05f
            val gapX0 = cars.filter { it.x0 < car.x0 }.maxOf { it.x0 + it.length }
            if (gapX1 > gapX0) {
                val faces = Box3D(gapX0 - 0.05f, gapX1, 1.32f, 3.55f, -1.28f, 1.28f)
                    .faces(Rgb.hex(0x22262C), 0.05f)
                    .map { pf ->
                        val n2 = pf.normal
                        pf to shade(pf.color, n2, st, 0.05f)
                    }.sortedByDescending { cam.depth(it.first.center) }
                for ((pf, col) in faces) {
                    val ppath = pathFromWorld(pr, pf.pts)
                    drawPath(ppath, col.c())
                }
                // vertical rubber folds on visible gangway side
                for (k in 0 until 5) {
                    val fx = lerp(gapX0, gapX1, k / 4f)
                    drawLine(
                        c8(0xFF111418),
                        pr.p(V3(fx, 1.38f, 1.29f)),
                        pr.p(V3(fx, 3.50f, 1.29f)),
                        strokeWidth = max(0.8f, pr.pxPerMeter(V3(fx, 2.5f, 1.3f)) * 0.035f),
                    )
                }
            }
        }

        // bogies & wheels (collected into poly list, depth sorted)
        val mechPolys = ArrayList<Poly3D>()
        val bogieCenters = bogiePositions(car)
        for (bc in bogieCenters) {
            val axles = if (car.kind == 'L') listOf(bc - 1.75f, bc, bc + 1.75f) else listOf(bc - 1.2f, bc + 1.2f)
            val wheelR = if (car.kind == 'L') 0.48f else 0.43f
            val wy = 0.20f + wheelR
            for (ax in axles) {
                for (sideZ in listOf(0.76f, -0.76f)) {
                    val cz = if (sideZ > 0) sideZ else sideZ
                    val cyl = CylZ(car.x0 + ax, wy, cz - 0.07f, cz + 0.07f, wheelR, 20)
                    mechPolys.addAll(cyl.faces(Rgb.hex(0x4A5563), Rgb.hex(0x252B33)))
                    // wheel hub cap slightly further out
                    val hub = CylZ(car.x0 + ax, wy, cz + 0.06f, cz + 0.12f, wheelR * 0.42f, 14)
                    mechPolys.addAll(hub.faces(Rgb.hex(0x596372), Rgb.hex(0x333B45)))
                }
                // axle bar
                mechPolys.addAll(Box3D(car.x0 + ax - 0.07f, car.x0 + ax + 0.07f, wy - 0.07f, wy + 0.07f, -0.8f, 0.8f)
                    .faces(Rgb.hex(0x20252C)))
            }
            val zSpan = 0.95f
            mechPolys.addAll(
                Box3D(car.x0 + bc - 2.15f, car.x0 + bc + 2.15f, wy + wheelR * 0.42f, 1.22f, -zSpan, zSpan)
                    .faces(Rgb.hex(0x262D36), 0.15f)
            )
            // side frame on near side for mechanical richness
            mechPolys.addAll(
                Box3D(car.x0 + bc - 1.95f, car.x0 + bc + 1.95f, wy + 0.05f, 1.20f, 0.88f, 1.05f)
                    .faces(Rgb.hex(0x2C343E), 0.2f)
            )
        }
        // underframe equipment boxes
        val equipSpans = if (car.kind == 'L') listOf(5.2f to 8.8f) else listOf(car.length * 0.36f to car.length * 0.64f)
        for ((ex0, ex1) in equipSpans) {
            mechPolys.addAll(
                Box3D(car.x0 + ex0, car.x0 + ex1, 0.74f, 1.22f, -1.25f, 1.24f)
                    .faces(Rgb.hex(0x2A313B), 0.12f)
            )
        }
        mechPolys.sortByDescending { cam.depth(it.center) }
        for (pf in mechPolys) {
            val col = if (pf.normal.dot(cam.camPos - pf.center) > -0.5f) {
                shade(pf.color, pf.normal, st, pf.gloss)
            } else pf.color
            drawPath(pathFromWorld(pr, pf.pts), col.c())
        }

        // vehicle shell polys
        val shell = carShellPolys(car, st, cam).sortedByDescending { cam.depth(it.center) }
        for (pf in shell) {
            // expand each face slightly toward screen outside its centroid to hide AA seams with 1 draw call
            val pts2 = ArrayList<Offset>(pf.pts.size)
            var cx = 0f
            var cy = 0f
            val prPts = pf.pts.map { pr.p(it) }
            for (q in prPts) { cx += q.x; cy += q.y }
            cx /= prPts.size
            cy /= prPts.size
            for (q in prPts) {
                val dx = q.x - cx
                val dy = q.y - cy
                pts2.add(Offset(q.x + dx * 0.045f, q.y + dy * 0.045f))
            }
            drawPath(polyPath(pts2), pf.color.c(pf.alpha))
        }

        // Painted overlays and glazing (smooth curved paths on the skin)
        drawCarLivery(pr, st, car, code)

        // Roof equipment + pantograph for this car (drawn after its roof, back-to-front cars)
        drawRoofDetails(pr, cam, st, car)
    }

    // ---------------- 3. Crisp highlights & lamp glows on the very front nose ----------------
    drawNoseFinishing(pr, cam, cars.first())
}

private fun bogiePositions(car: CarSpec): List<Float> = when (car.kind) {
    'L' -> listOf(3.1f, 10.7f)
    'P' -> listOf(3.1f, car.length - 3.1f)
    'S' -> listOf(3.0f, car.length - 3.0f)
    else -> listOf(5.3f, car.length - 3.3f)
}

// ---------------------------------------------------------------------------
// Livery, windows, doors, lights on curved surfaces
// ---------------------------------------------------------------------------

private fun DrawScope.drawCarLivery(
    pr: Projector,
    st: SceneTheme,
    car: CarSpec,
    code: String?,
) {
    val L = car.length
    val nl = car.noseLen
    val sideN = car.normalAt(nl * 1.2f + 2f, 10.5f)
    val sidePaint = shade(car.bodyColor, sideN, st, 0.40f)

    val flankPath = patchPath(pr, car, nl * 0.95f, L - 0.08f, 2.4f, 13.85f, 30, 4)
    val fpA = pr.p(car.surf(nl, 13.8f))
    val fpB = pr.p(car.surf(nl, 2.5f))
    val (g0, g1, g2, g3) = when (car.kind) {
        'P' -> listOf(c8(0x00FFFFFF), c8(0x12FFFFFF), c8(0x14000000), c8(0x2A0A1710))
        'L' -> listOf(c8(0x00FFFFFF), c8(0x1AFFFFFF), c8(0x18000000), c8(0x38140608))
        else -> listOf(c8(0x00FFFFFF), c8(0x1AFFFFFF), c8(0x10000000), c8(0x2A101824))
    }
    drawPath(flankPath, Brush.linearGradient(listOf(g0, g1, g2, g3), start = fpA, end = fpB))

    val roofBand = patchPath(pr, car, nl * 0.85f, L - 0.1f, 14.6f, 23.2f, 24, 3)
    drawPath(roofBand, Brush.linearGradient(listOf(c8(0x00FFFFFF), c8(0x30FFFFFF), c8(0x00FFFFFF)), start = pr.p(car.surf(nl, 15f)), end = pr.p(car.surf(nl, 22f))))

    drawLine(
        c8(0x667E8EA0),
        pr.p(car.surf(nl * 1.1f, 6.15f)),
        pr.p(car.surf(L - 0.1f, 6.15f)),
        strokeWidth = max(0.8f, pr.pxPerMeter(car.surf(nl, 6f)) * 0.022f),
    )

    when (car.kind) {
        'G' -> {
            val doors = listOf(L - 1.95f to L - 1.05f, nl + 0.95f to nl + 1.95f)
            drawDoorOutlines(pr, car, doors, sidePaint)
            drawTaperedBand(pr, car, nl * 0.16f, nl * 1.15f, L - 0.04f, 10.28f, 11.96f, car.accent)
            drawPath(patchPath(pr, car, nl * 0.92f, L - 0.05f, 14.08f, 14.30f, 24, 2), car.accent.c())
            drawWindowBand(pr, car, nl * 0.96f, L - 0.30f, 12.12f, 13.88f, pillarGap = 1.95f, pillarW = 0.05f, bodyCol = Rgb.hex(0x2B3644))
            drawDoorWindows(pr, car, doors)
            if (code != null && code.isNotBlank()) {
                drawSideText(pr, car, xStart = nl + 2.65f, yBottom = 1.80f, text = code.trim().uppercase(), color = Rgb.hex(0xB8141F).c(), heightM = 0.33f, maxLenM = 2.9f)
            }
        }
        'D' -> {
            val doors = listOf(L - 2.05f to L - 0.95f, nl + 0.85f to nl + 1.95f)
            drawDoorOutlines(pr, car, doors, sidePaint)
            drawPath(patchPath(pr, car, nl * 0.36f, L - 0.04f, 10.05f, 11.96f, 30, 3), car.accent.c())
            drawPath(patchPath(pr, car, nl * 0.36f, L - 0.04f, 9.74f, 10.05f, 24, 2), car.accent2.c())
            drawWindowBand(pr, car, nl * 0.95f, L - 0.32f, 12.08f, 13.90f, pillarGap = 1.95f, pillarW = 0.14f, bodyCol = Rgb.hex(0xDDE6F0))
            drawDoorWindows(pr, car, doors)
            if (code != null && code.isNotBlank()) {
                drawSideText(pr, car, xStart = nl + 2.5f, yBottom = 1.80f, text = code.trim().uppercase(), color = Rgb.hex(0x154A8C).c(), heightM = 0.33f, maxLenM = 3.0f)
            }
        }
        'C' -> {
            val doors = listOf(3.95f to 5.25f, 8.65f to 9.95f, L - 2.05f to L - 0.95f)
            drawDoorOutlines(pr, car, doors, sidePaint)
            drawPath(patchPath(pr, car, nl * 0.42f, L - 0.04f, 10.3f, 11.95f, 26, 3), car.accent.c())
            drawPath(patchPath(pr, car, nl * 0.85f, L - 0.05f, 14.08f, 14.32f, 20, 2), car.accent.c())
            drawWindowBand(pr, car, nl * 0.96f, L - 0.3f, 12.04f, 13.92f, pillarGap = 2.25f, pillarW = 0.20f, bodyCol = Rgb.hex(0xE8ECF2))
            drawDoorWindows(pr, car, doors)
            if (code != null && code.isNotBlank()) {
                drawSideText(pr, car, xStart = 5.85f, yBottom = 1.82f, text = code.trim().uppercase(), color = Rgb.hex(0xC42B63).c(), heightM = 0.32f, maxLenM = 2.4f)
            }
        }
        'S' -> {
            val doors = listOf(2.35f to 3.80f, 6.30f to 7.75f, 10.25f to 11.70f, 14.20f to 15.65f)
            drawDoorOutlines(pr, car, doors, sidePaint, topRing = 14.85f, frameCol = c8(0x6610282C))
            drawPath(patchPath(pr, car, nl * 0.18f, L - 0.04f, 6.10f, 11.95f, 30, 3), car.accent.c())
            drawPath(patchPath(pr, car, nl * 0.18f, L - 0.04f, 11.93f, 12.07f, 24, 2), c8(0xE6FFFFFF))
            val winGroups = listOf(4.10f to 5.95f, 8.05f to 9.90f, 12.00f to 13.85f, 15.95f to 18.25f)
            for ((gx0, gx1) in winGroups) {
                drawGlassPane(pr, car, gx0, gx1, 12.18f, 13.74f)
            }
            drawGlassPane(pr, car, 1.38f, 2.12f, 12.18f, 13.74f)
            drawDoorWindows(pr, car, doors)
            if (code != null && code.isNotBlank()) {
                drawSideText(pr, car, xStart = 4.22f, yBottom = 1.78f, text = code.trim().uppercase(), color = c8(0xFFFFFFFF), heightM = 0.33f, maxLenM = 1.62f)
            }
        }
        'L' -> drawLocoLivery(pr, st, car, code)
        'P' -> drawCoachLivery(pr, car)
    }
}

private fun DrawScope.drawTaperedBand(
    pr: Projector,
    car: CarSpec,
    xStart: Float,
    xFull: Float,
    xEnd: Float,
    sBot: Float,
    sTop: Float,
    col: Rgb,
) {
    val pts = ArrayList<Offset>()
    val nx = 28
    for (i in 0..nx) {
        val x = lerp(xStart, xEnd, i / nx.toFloat())
        val t = smooth((x - xStart) / (xFull - xStart).coerceAtLeast(0.05f))
        val mid = lerp((sBot + sTop) * 0.5f + 0.35f, (sBot + sTop) * 0.5f, t)
        val half = (sTop - sBot) * 0.5f * t + 0.04f
        pts.add(pr.p(car.surf(x, mid + half)))
    }
    for (i in nx downTo 0) {
        val x = lerp(xStart, xEnd, i / nx.toFloat())
        val t = smooth((x - xStart) / (xFull - xStart).coerceAtLeast(0.05f))
        val mid = lerp((sBot + sTop) * 0.5f + 0.35f, (sBot + sTop) * 0.5f, t)
        val half = (sTop - sBot) * 0.5f * t + 0.04f
        pts.add(pr.p(car.surf(x, mid - half)))
    }
    drawPath(polyPath(pts), col.c())
}

private fun DrawScope.drawGlassPane(pr: Projector, car: CarSpec, x0: Float, x1: Float, sBot: Float, sTop: Float) {
    if (x1 - x0 < 0.1f) return
    val p = patchPath(pr, car, x0, x1, sBot, sTop, 6, 3)
    drawPath(
        p,
        Brush.linearGradient(
            listOf(c8(0xFF33465E), c8(0xFF15202D), c8(0xFF0E1620), c8(0xFF1C2938)),
            start = pr.p(car.surf(x0, sTop)),
            end = pr.p(car.surf(x1, sBot)),
        ),
    )
    val q = listOf(
        car.surf(x0 + (x1 - x0) * 0.18f, sTop - 0.06f),
        car.surf(x0 + (x1 - x0) * 0.42f, sTop - 0.06f),
        car.surf(x0 + (x1 - x0) * 0.24f, sBot + 0.08f),
        car.surf(x0 + (x1 - x0) * 0.04f, sBot + 0.08f),
    )
    drawPath(pathFromWorld(pr, q), c8(0x24FFFFFF))
}

private fun DrawScope.drawDoorOutlines(pr: Projector, car: CarSpec, doors: List<Pair<Float, Float>>, sidePaint: Rgb, topRing: Float = 14.45f, frameCol: Color = c8(0x4D1C2633)) {
    for ((x0, x1) in doors) {
        val p = patchPath(pr, car, x0, x1, 4.95f, topRing, 5, 5)
        drawPath(p, sidePaint.c())
        drawPath(p, frameCol, style = Stroke(width = max(0.7f, pr.pxPerMeter(car.surf(x0, 10f)) * 0.024f)))
    }
}

private fun DrawScope.drawDoorWindows(pr: Projector, car: CarSpec, doors: List<Pair<Float, Float>>) {
    for ((x0, x1) in doors) {
        val w = x1 - x0
        if (w > 1.22f) {
            // twin-leaf commuter door: two narrow glass windows separated by center pillar
            val pw = w * 0.20f
            drawGlassPane(pr, car, x0 + w * 0.11f, x0 + w * 0.11f + pw, 12.22f, 13.66f)
            drawGlassPane(pr, car, x1 - w * 0.11f - pw, x1 - w * 0.11f, 12.22f, 13.66f)
        } else {
            // single plug door narrow window
            drawGlassPane(pr, car, x0 + w * 0.24f, x1 - w * 0.24f, 12.22f, 13.66f)
        }
    }
}

private fun DrawScope.drawWindowBand(
    pr: Projector,
    car: CarSpec,
    x0: Float,
    x1: Float,
    sBot: Float,
    sTop: Float,
    pillarGap: Float,
    pillarW: Float,
    bodyCol: Rgb,
) {
    if (x1 <= x0) return
    val p0 = pr.p(car.surf(x0, sTop))
    val p1 = pr.p(car.surf(x0, sBot))
    val glassBrush = Brush.linearGradient(
        listOf(c8(0xFF3B4D63), c8(0xFF1B2634), c8(0xFF253447), c8(0xFF101821)),
        start = Offset(p0.x, p0.y),
        end = Offset(p1.x + 14f, p1.y + 4f),
    )
    drawPath(patchPath(pr, car, x0, x1, sBot, sTop, 30, 3), glassBrush)
    // glass sheen diagonal band along whole window ribbon
    val sheenPts = ArrayList<V3>()
    for (i in 0..24) {
        val xx = lerp(x0, x1, i / 24f)
        sheenPts.add(car.surf(xx, lerp(sBot, sTop, 0.62f)))
    }
    for (i in 24 downTo 0) {
        val xx = lerp(x0, x1, i / 24f)
        sheenPts.add(car.surf(xx, lerp(sBot, sTop, 0.82f)))
    }
    drawPath(pathFromWorld(pr, sheenPts), c8(0x10FFFFFF))

    var wx = x0 + pillarGap * 0.72f
    while (wx < x1 - 0.35f) {
        drawPath(patchPath(pr, car, wx - pillarW * 0.5f, wx + pillarW * 0.5f, sBot - 0.02f, sTop + 0.02f, 4, 2), bodyCol.c())
        val rx0 = max(x0 + 0.05f, wx - pillarGap + pillarW * 0.5f + 0.12f)
        val rx1 = min(wx - pillarW * 0.5f - 0.10f, x1 - 0.05f)
        if (rx1 - rx0 > 0.35f) {
            val q = listOf(
                car.surf(rx0 + 0.22f, sTop - 0.05f),
                car.surf(rx0 + 0.62f, sTop - 0.05f),
                car.surf(rx0 + 0.10f, sBot + 0.06f),
                car.surf(rx0 - 0.24f, sBot + 0.06f),
            )
            drawPath(pathFromWorld(pr, q), c8(0x22FFFFFF))
        }
        wx += pillarGap
    }
    val e0 = pr.p(car.surf(x0, sTop))
    val e1 = pr.p(car.surf(x1, sTop))
    drawLine(c8(0x88DCE8F5), e0, e1, strokeWidth = max(0.8f, pr.pxPerMeter(car.surf(x0, sTop)) * 0.025f))
}

private fun DrawScope.drawLocoLivery(pr: Projector, st: SceneTheme, car: CarSpec, code: String?) {
    // dark roof fascia strip along top edge (above window top s~15.5 up to shoulder 17)
    // cab side door outline and window
    val lsp = shade(car.bodyColor, car.normalAt(2f, 10f), st, 0.2f)
    drawPath(patchPath(pr, car, 1.38f, 2.42f, 5.4f, 14.2f, 4, 4), lsp.c())
    drawPath(patchPath(pr, car, 1.38f, 2.42f, 5.4f, 14.2f, 4, 4), c8(0x33420E12), style = Stroke(width = 1f))
    drawPath(
        patchPath(pr, car, 1.60f, 2.22f, 12.3f, 13.9f, 4, 2),
        Brush.linearGradient(listOf(c8(0xFF3C5068), c8(0xFF16212C)), start = pr.p(car.surf(1.6f, 14f)), end = pr.p(car.surf(2.2f, 12f))),
    )
    // large rectangular locomotive side window above white waist stripe
    drawPath(
        patchPath(pr, car, 2.85f, 4.45f, 11.85f, 14.4f, 6, 3),
        Brush.linearGradient(listOf(c8(0xFF3E536C), c8(0xFF16212C)), start = pr.p(car.surf(3f, 14.4f)), end = pr.p(car.surf(4f, 11.85f))),
    )
    // radiator louver grille on side
    val gx0 = 5.4f
    val gx1 = 9.5f
    drawPath(patchPath(pr, car, gx0, gx1, 12.05f, 14.5f, 6, 2), c8(0xFF2A1A1D))
    for (i in 0 until 6) {
        val ss = lerp(12.2f, 14.35f, (i + 0.5f) / 6f)
        drawLine(c8(0xFF6E2E32), pr.p(car.surf(gx0 + 0.06f, ss)), pr.p(car.surf(gx1 - 0.06f, ss)), strokeWidth = max(0.7f, pr.pxPerMeter(car.surf(gx0, ss)) * 0.035f))
    }
    // grab irons & footsteps near cab door
    val stepW = max(1f, pr.pxPerMeter(car.surf(2f, 8f)) * 0.035f)
    drawLine(c8(0xFFE6E1D5), pr.p(car.surf(1.22f, 14.2f)), pr.p(car.surf(1.22f, 5.2f)), strokeWidth = stepW)
    drawLine(c8(0xFFE6E1D5), pr.p(car.surf(2.56f, 14.2f)), pr.p(car.surf(2.56f, 5.2f)), strokeWidth = stepW)
    for (yy in listOf(6.2f, 5.1f, 4.0f)) {
        drawLine(c8(0xFFB9BEC6), pr.p(car.surf(1.4f, yy)), pr.p(car.surf(2.38f, yy)), strokeWidth = stepW)
    }

    if (code != null && code.isNotBlank()) {
        drawSideText(pr, car, xStart = 5.55f, yBottom = 1.60f, text = code.trim().uppercase(), color = c8(0xFFF7F1E3), heightM = 0.36f, maxLenM = 4.2f)
    }
    drawLocoFront(pr, car)
}

private fun DrawScope.drawLocoFront(pr: Projector, car: CarSpec) {
    // Front face surface sits around lx ~ 0..0.35; build two windshields on slightly curved front plane x = 0.02
    val fx = car.x0 - 0.015f
    fun frontPt(y: Float, z: Float) = pr.p(V3(fx, y, z))
    // black mask region across front
    val mask = listOf(frontPt(3.66f, -1.36f), frontPt(3.66f, 1.36f), frontPt(2.70f, 1.36f), frontPt(2.70f, -1.36f))
    drawPath(polyPath(mask), c8(0xFF161B22))
    // two windshields with blue-slate glass gradient
    for ((z0, z1) in listOf(-1.24f to -0.10f, 0.10f to 1.24f)) {
        val q = listOf(frontPt(3.58f, z0), frontPt(3.58f, z1), frontPt(2.80f, z1), frontPt(2.80f, z0))
        drawPath(
            polyPath(q),
            Brush.linearGradient(listOf(c8(0xFF3D526B), c8(0xFF16212D), c8(0xFF222F3E)), start = frontPt(3.58f, z0), end = frontPt(2.8f, z1)),
        )
        // glass reflection slash
        val sl = listOf(frontPt(3.56f, z0 + 0.14f), frontPt(3.56f, z0 + 0.38f), frontPt(2.82f, z0 + 0.68f), frontPt(2.82f, z0 + 0.44f))
        drawPath(polyPath(sl), c8(0x33FFFFFF))
        // wiper blade angled
        drawLine(c8(0xFF0E1217), frontPt(2.82f, (z0 + z1) * 0.5f), frontPt(3.28f, (z0 + z1) * 0.5f - 0.36f), strokeWidth = max(1f, pr.pxPerMeter(V3(0f, 3f, z0)) * 0.04f), cap = StrokeCap.Round)
        drawCircle(c8(0xFF2A3038), radius = pr.pxPerMeter(V3(0f, 2.82f, z0)) * 0.045f, center = frontPt(2.82f, (z0 + z1) * 0.5f))
    }
    // central top headlamp housing + warm glowing main headlight
    val topLamp = frontPt(3.74f, 0f)
    val pxm = pr.pxPerMeter(V3(0f, 3.74f, 0f))
    drawCircle(c8(0xFF2A2F36), radius = pxm * 0.17f, center = topLamp)
    drawCircle(
        Brush.radialGradient(listOf(c8(0xFFFFFBE8), c8(0xFFFFE9A8), c8(0xFFFFD98A)), center = topLamp, radius = pxm * 0.14f),
        radius = pxm * 0.125f,
        center = topLamp,
    )
    drawCircle(Brush.radialGradient(listOf(c8(0x77FFE6A3), c8(0x00FFE6A3)), center = topLamp, radius = pxm * 0.55f), radius = pxm * 0.55f, center = topLamp)
    // lower marker lamps left & right + warm glow
    for (zz in listOf(-1.04f, 1.04f)) {
        val c = frontPt(2.28f, zz)
        drawCircle(c8(0xFF1E232A), radius = pxm * 0.16f, center = c)
        drawCircle(c8(0xFFFFF4D6), radius = pxm * 0.115f, center = c)
        drawCircle(Brush.radialGradient(listOf(c8(0x66FFE4A0), c8(0x00FFE4A0)), center = c, radius = pxm * 0.50f), radius = pxm * 0.50f, center = c)
    }
    // red pilot plough at bottom of nose (clean flat front face + near side face)
    val px0 = car.x0 - 0.24f
    val plFront = listOf(
        pr.p(V3(px0, 1.16f, -1.28f)), pr.p(V3(px0, 1.16f, 1.28f)),
        pr.p(V3(px0 + 0.10f, 0.44f, 1.20f)), pr.p(V3(px0 + 0.10f, 0.44f, -1.20f)),
    )
    drawPath(polyPath(plFront), c8(0xFF8E151B))
    val plSide = listOf(
        pr.p(V3(px0, 1.16f, 1.28f)), pr.p(V3(car.x0 + 0.45f, 1.16f, 1.45f)),
        pr.p(V3(car.x0 + 0.48f, 0.46f, 1.42f)), pr.p(V3(px0 + 0.10f, 0.44f, 1.20f)),
    )
    drawPath(polyPath(plSide), c8(0xFFA61B22))
    drawPath(polyPath(listOf(
        pr.p(V3(car.x0 - 0.46f, 0.96f, -0.18f)), pr.p(V3(car.x0 - 0.46f, 0.96f, 0.18f)),
        pr.p(V3(car.x0 - 0.46f, 0.76f, 0.18f)), pr.p(V3(car.x0 - 0.46f, 0.76f, -0.18f)),
    )), c8(0xFF22272E))
    drawLine(c8(0xFF3C444F), pr.p(V3(car.x0 - 0.42f, 0.86f, 0f)), pr.p(V3(px0, 0.86f, 0f)), strokeWidth = max(1.5f, pxm * 0.12f))
}

private fun sidePaintFor(car: CarSpec): Rgb = shade(car.bodyColor, car.normalAt(3f, 10f), SceneTheme(false), 0.2f)

private fun DrawScope.drawCoachLivery(pr: Projector, car: CarSpec) {
    val L = car.length
    var x = 1.55f
    while (x + 1.30f < L - 1.2f) {
        val p = patchPath(pr, car, x, x + 1.28f, 12.10f, 13.88f, 6, 3)
        val g = Brush.linearGradient(
            listOf(c8(0xFF3A4B4B), c8(0xFF15231F), c8(0xFF1E2E29)),
            start = pr.p(car.surf(x, 13.88f)),
            end = pr.p(car.surf(x + 1.28f, 12.10f)),
        )
        drawPath(p, g)
        val q = listOf(
            car.surf(x + 0.18f, 13.80f), car.surf(x + 0.52f, 13.80f),
            car.surf(x + 0.34f, 12.18f), car.surf(x + 0.08f, 12.18f),
        )
        drawPath(pathFromWorld(pr, q), c8(0x22FFFFFF))
        x += 2.08f
    }
    val c0 = pr.p(car.surf(0.5f, 11.92f))
    val c1 = pr.p(car.surf(L - 0.2f, 11.92f))
    drawLine(c8(0x66F5D98A), c0, c1, strokeWidth = max(0.7f, pr.pxPerMeter(car.surf(5f, 12f)) * 0.02f))
    drawDoorOutlines(pr, car, listOf(0.55f to 1.35f), sidePaintFor(car))
    drawDoorWindows(pr, car, listOf(0.55f to 1.35f))
}

private fun DrawScope.drawSideText(
    pr: Projector,
    car: CarSpec,
    xStart: Float,
    yBottom: Float,
    text: String,
    color: Color,
    heightM: Float,
    maxLenM: Float,
) {
    // Compute 3D positions on near flank at given height (approx ring position for that y)
    fun surfAtHeight(lx: Float, yTarget: Float): V3 {
        // binary search ringPos in [36, 45] for y == yTarget
        var lo = 2.5f
        var hi = 13.0f
        for (i in 0 until 14) {
            val mid = (lo + hi) * 0.5f
            val y = car.surf(lx, mid).y
            if (y > yTarget) hi = mid else lo = mid
        }
        val p = car.surf(lx, (lo + hi) * 0.5f)
        // lift slightly outward along +Z so text sits on paint
        return V3(p.x, p.y, p.z + 0.015f)
    }

    val baseL = surfAtHeight(xStart, yBottom)
    val upL = surfAtHeight(xStart, yBottom + 1f)
    val fwdL = surfAtHeight(xStart + 1f, yBottom)
    val sb = pr.p(baseL)
    val su = pr.p(upL)
    val sf = pr.p(fwdL)
    // vertical up vector in screen (toward sky); text ty is negative above baseline so we need V_down = sb - su per meter
    val upXm = sb.x - su.x // per 1m down
    val upYm = sb.y - su.y
    val fxm = sf.x - sb.x
    val fym = sf.y - sb.y

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = android.graphics.Color.argb(
            (color.alpha * 255f).toInt().coerceIn(0, 255),
            (color.red * 255f).toInt().coerceIn(0, 255),
            (color.green * 255f).toInt().coerceIn(0, 255),
            (color.blue * 255f).toInt().coerceIn(0, 255),
        )
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textSize = 100f
    }
    val w100 = paint.measureText(text).coerceAtLeast(1f)
    // cap height at 100px textSize is ~72.5px
    val sU0 = heightM / 72.5f
    val sU = min(sU0, maxLenM / w100)
    val m = Matrix()
    m.setValues(
        floatArrayOf(
            fxm * sU, upXm * sU, sb.x,
            fym * sU, upYm * sU, sb.y,
            0f, 0f, 1f,
        )
    )
    drawContext.canvas.nativeCanvas.save()
    drawContext.canvas.nativeCanvas.concat(m)
    drawContext.canvas.nativeCanvas.drawText(text, 0f, 0f, paint)
    drawContext.canvas.nativeCanvas.restore()
}

// ---------------------------------------------------------------------------
// Roof equipment and pantographs
// ---------------------------------------------------------------------------

private fun DrawScope.drawRoofDetails(pr: Projector, cam: Camera, st: SceneTheme, car: CarSpec) {
    val roofY = car.profile(car.length * 0.5f).second
    val boxes = ArrayList<Poly3D>()
    val acUnits = ArrayList<Triple<Float, Float, Float>>() // cx0, cx1, roofY
    when (car.kind) {
        'L' -> {
            boxes.addAll(Box3D(car.x0 + 4.6f, car.x0 + 5.9f, roofY - 0.02f, roofY + 0.20f, -0.52f, 0.52f).faces(Rgb.hex(0x555D67), 0.3f))
            boxes.addAll(Box3D(car.x0 + 8.7f, car.x0 + 9.9f, roofY - 0.02f, roofY + 0.18f, -0.55f, 0.55f).faces(Rgb.hex(0x4C535D), 0.25f))
        }
        'P' -> {
            for (cx in listOf(3.2f, car.length - 5.8f)) {
                acUnits.add(Triple(car.x0 + cx, car.x0 + cx + 2.6f, roofY))
            }
        }
        'S' -> acUnits.add(Triple(car.x0 + 4.1f, car.x0 + 7.6f, roofY))
        'G' -> acUnits.add(Triple(car.x0 + car.length * 0.44f, car.x0 + car.length * 0.44f + 2.3f, roofY))
        'D' -> acUnits.add(Triple(car.x0 + car.length * 0.40f, car.x0 + car.length * 0.40f + 2.3f, roofY))
        else -> {}
    }
    for ((ax0, ax1, ry) in acUnits) {
        boxes.addAll(Box3D(ax0, ax1, ry - 0.05f, ry + 0.20f, -0.92f, 0.92f).faces(Rgb.hex(0xAEB8C2), 0.28f))
    }
    boxes.sortByDescending { cam.depth(it.center) }
    for (pf in boxes) {
        if (pf.normal.dot(cam.camPos - pf.center) > 0f) {
            val pp = pathFromWorld(pr, pf.pts)
            drawPath(pp, shade(pf.color, pf.normal, st, pf.gloss).c())
            drawPath(pp, c8(0x2A1E2630), style = Stroke(width = 0.6f))
        }
    }
    // AC grille slots on near top edge for detail
    for ((ax0, ax1, ry) in acUnits) {
        for (i in 0 until 5) {
            val gx = lerp(ax0 + 0.22f, ax1 - 0.22f, i / 4f)
            drawLine(c8(0x66707C88), pr.p(V3(gx, ry + 0.205f, -0.55f)), pr.p(V3(gx, ry + 0.205f, 0.55f)), strokeWidth = max(0.8f, pr.pxPerMeter(V3(gx, ry, 0f)) * 0.03f))
        }
    }

    if (car.kind != 'P') {
        val px = when (car.kind) {
            'L' -> car.x0 + 6.9f
            'G' -> car.x0 + car.length * 0.76f
            'D' -> car.x0 + car.length * 0.62f
            'C' -> car.x0 + car.length * 0.66f
            'S' -> car.x0 + car.length * 0.78f
            else -> car.x0 + 5f
        }
        val lift = if (car.kind == 'L') 1.52f else 1.44f
        drawPantograph(pr, V3(px, roofY + 0.02f, 0f), lift)
        if (car.kind == 'L') {
            drawPantograph(pr, V3(car.x0 + 3.85f, roofY + 0.04f, 0f), 0.44f)
        }
    }
}

private fun DrawScope.drawPantograph(pr: Projector, base: V3, lift: Float) {
    val k = (lift / 1.52f).coerceIn(0.2f, 1.3f)
    val darkM = c8(0xFF38414C)
    val midM = c8(0xFF5C6775)
    val hiM = c8(0xFFBCC7D4)
    val w = pr.pxPerMeter(base)
    val rodW = max(1.8f, w * 0.095f)
    val thinW = max(1.0f, w * 0.05f)

    for (ix in listOf(-0.95f, 0.90f)) {
        val pA = base + V3(ix, 0.02f, 0f)
        val pB = base + V3(ix, 0.28f * k + 0.04f, 0f)
        drawLine(c8(0xFF454E59), pr.p(pA), pr.p(pB), strokeWidth = rodW * 1.7f, cap = StrokeCap.Round)
        drawLine(c8(0xFF9AA5B2), pr.p(pA + V3(0f, 0.05f, 0f)), pr.p(pB - V3(0f, 0.03f, 0f)), strokeWidth = rodW * 0.85f, cap = StrokeCap.Butt)
    }
    val footA = base + V3(-0.95f, 0.30f * k + 0.04f, 0f)
    val footB = base + V3(0.90f, 0.30f * k + 0.04f, 0f)
    drawLine(darkM, pr.p(footA), pr.p(footB), strokeWidth = rodW * 0.8f, cap = StrokeCap.Round)

    val elbow = base + V3(0.62f - 0.10f * (1f - k), 0.26f + lift * 0.46f, 0f)
    val head = base + V3(-0.48f, 0.32f + lift, 0f)

    drawLine(darkM, pr.p(footA), pr.p(elbow), strokeWidth = rodW * 1.25f, cap = StrokeCap.Round)
    drawLine(midM, pr.p(footA), pr.p(elbow), strokeWidth = rodW * 0.62f, cap = StrokeCap.Round)
    drawLine(hiM, pr.p(footA + V3(0f, 0.02f, 0f)), pr.p(elbow + V3(0f, 0.02f, 0f)), strokeWidth = rodW * 0.22f, cap = StrokeCap.Round)

    drawLine(darkM, pr.p(elbow), pr.p(head), strokeWidth = rodW * 1.02f, cap = StrokeCap.Round)
    drawLine(midM, pr.p(elbow), pr.p(head), strokeWidth = rodW * 0.48f, cap = StrokeCap.Round)

    val rodTop = elbow + (head - elbow) * 0.68f
    drawLine(c8(0xFF9AA6B4), pr.p(footB), pr.p(rodTop), strokeWidth = thinW, cap = StrokeCap.Round)

    val hL = head + V3(0f, 0.06f, -1.02f)
    val hR = head + V3(0f, 0.06f, 1.02f)
    drawLine(c8(0xFF8A96A4), pr.p(head), pr.p(head + V3(0f, 0.06f, 0f)), strokeWidth = thinW * 1.4f)
    drawLine(c8(0xFF20262D), pr.p(hL), pr.p(hR), strokeWidth = max(2.0f, w * 0.105f), cap = StrokeCap.Round)
    for (sgn in listOf(-1f, 1f)) {
        val p0 = head + V3(0f, 0.06f, sgn * 0.88f)
        val p1 = head + V3(0f, -0.06f, sgn * 1.22f)
        drawLine(darkM, pr.p(p0), pr.p(p1), strokeWidth = thinW * 1.25f, cap = StrokeCap.Round)
    }
}

// ---------------------------------------------------------------------------
// Front windshields, lamp graphics and reflections for EMUs (G / D / C / S)
// ---------------------------------------------------------------------------

private fun DrawScope.drawNoseFinishing(pr: Projector, cam: Camera, car: CarSpec) {
    val nl = car.noseLen
    when (car.kind) {
        'G' -> {
            drawCabGlass(pr, car, u0 = 0.10f, u1 = 0.72f, sL = 17.6f, sR = 30.4f, uLift = 0.075f, main = listOf(c8(0xFF2B3B4F), c8(0xFF111923), c8(0xFF0A1017)))
            drawCabBrowRibbon(pr, car, u0 = 0.095f, sL = 17.6f, sR = 30.4f, uLift = 0.075f, col = car.accent)
        }
        'D' -> drawCabGlass(pr, car, u0 = 0.10f, u1 = 0.63f, sL = 18.0f, sR = 30.0f, uLift = 0.065f, main = listOf(c8(0xFF2A3B50), c8(0xFF121D29), c8(0xFF0B121B)))
        'C' -> drawCabGlass(pr, car, u0 = 0.05f, u1 = 0.70f, sL = 17.4f, sR = 30.6f, uLift = 0.09f, main = listOf(c8(0xFF24313F), c8(0xFF141C24), c8(0xFF0D131A)))
        'S' -> drawSuburbFront(pr, car)
        else -> {}
    }
    if (car.kind != 'S') {
        val (lxPos, sNear, lampStyle) = when (car.kind) {
            'G' -> Triple(nl * 0.25f, 18.4f, 0)
            'D' -> Triple(nl * 0.23f, 18.0f, 1)
            'C' -> Triple(nl * 0.20f, 18.2f, 2)
            else -> Triple(0f, 0f, -1)
        }
        for (side in listOf(1f, -1f)) {
            val sC = if (side > 0) sNear else 48f - sNear
            drawEmuHeadlamp(pr, cam, car, lxPos, sC, lampStyle)
        }
    }
}

private fun DrawScope.drawSuburbFront(pr: Projector, car: CarSpec) {
    // Squarish boxy front face on plane x = car.x0 - 0.012: big black visor with two panes + teal lower apron
    val fx = car.x0 - 0.015f
    fun fp(y: Float, z: Float) = pr.p(V3(fx, y, z))
    // overall black window mask with slightly rounded corners approximated by dense polygon
    val mask = listOf(fp(3.50f, -1.38f), fp(3.56f, -1.30f), fp(3.56f, 1.30f), fp(3.50f, 1.38f), fp(2.38f, 1.38f), fp(2.34f, 1.30f), fp(2.34f, -1.30f), fp(2.38f, -1.38f))
    drawPath(polyPath(mask), c8(0xFF141B22))
    for ((z0, z1) in listOf(-1.26f to -0.08f, 0.08f to 1.26f)) {
        val q = listOf(fp(3.44f, z0), fp(3.44f, z1), fp(2.46f, z1), fp(2.46f, z0))
        drawPath(polyPath(q), Brush.linearGradient(listOf(c8(0xFF3A5060), c8(0xFF16232D), c8(0xFF1E2E3A)), start = fp(3.44f, z0), end = fp(2.46f, z1)))
        drawPath(polyPath(listOf(fp(3.42f, z0 + 0.12f), fp(3.42f, z0 + 0.36f), fp(2.48f, z0 + 0.66f), fp(2.48f, z0 + 0.42f))), c8(0x2BFFFFFF))
    }
    // dark destination display frame above mask (no text)
    drawPath(polyPath(listOf(fp(3.68f, -0.72f), fp(3.68f, 0.72f), fp(3.57f, 0.72f), fp(3.57f, -0.72f))), c8(0xFF161D24))
    // square-ish LED headlights on front lower apron, with dark bezel + bright core (surface polygons only, no floating circles)
    val pxm = pr.pxPerMeter(V3(fx, 2f, 0f))
    for (zz in listOf(-0.98f, 0.98f)) {
        val bezel = listOf(fp(2.16f, zz - 0.25f), fp(2.16f, zz + 0.25f), fp(1.88f, zz + 0.25f), fp(1.88f, zz - 0.25f))
        drawPath(polyPath(bezel), c8(0xFF1D262D))
        val core = listOf(fp(2.10f, zz - 0.18f), fp(2.10f, zz + 0.18f), fp(1.94f, zz + 0.18f), fp(1.94f, zz - 0.18f))
        drawPath(polyPath(core), c8(0xFFF5FBFF))
        drawCircle(
            Brush.radialGradient(listOf(c8(0x55D8F4FF), c8(0x00D8F4FF)), center = fp(2.02f, zz), radius = pxm * 0.38f),
            radius = pxm * 0.38f,
            center = fp(2.02f, zz),
        )
    }
}

private fun DrawScope.drawCabGlass(
    pr: Projector,
    car: CarSpec,
    u0: Float,
    u1: Float,
    sL: Float,
    sR: Float,
    uLift: Float,
    main: List<Color>,
) {
    val nl = car.noseLen
    val steps = 26
    val topPts = ArrayList<Offset>()
    val botPts = ArrayList<Offset>()
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        val s = lerp(sL, sR, t)
        val edge = (2f * t - 1f)
        val arch = 1f - edge * edge
        val uT = u1 - 0.05f * (1f - arch) + uLift * 0.35f * arch
        val uB = u0 + uLift * (1f - arch) + 0.015f * arch
        topPts.add(pr.p(car.surf(nl * uT, s)))
        botPts.add(pr.p(car.surf(nl * uB.coerceAtLeast(0.03f), s)))
    }
    val poly = ArrayList<Offset>()
    poly.addAll(botPts)
    for (i in topPts.size - 1 downTo 0) poly.add(topPts[i])
    val path = polyPath(poly)
    val cMid = pr.p(car.surf(nl * (u0 + u1) * 0.5f, 24f))
    val cLow = pr.p(car.surf(nl * u0, 24f))
    drawPath(path, Brush.linearGradient(main, start = cMid, end = cLow))
    // subtle glossy top sheen band along glass
    val r1 = ArrayList<Offset>()
    val r2 = ArrayList<Offset>()
    for (i in 0..16) {
        val t = lerp(0.10f, 0.60f, i / 16f)
        val ss = lerp(sL, sR, t)
        r1.add(pr.p(car.surf(nl * (u1 - 0.04f), ss)))
        r2.add(pr.p(car.surf(nl * (u1 - 0.11f), ss)))
    }
    val rp = ArrayList<Offset>()
    rp.addAll(r1)
    for (i in r2.size - 1 downTo 0) rp.add(r2[i])
    drawPath(polyPath(rp), c8(0x2CE8F4FF))

    if (car.kind == 'D') {
        val pA = pr.p(car.surf(nl * (u0 + uLift), 24f))
        val pB = pr.p(car.surf(nl * (u1 - 0.03f), 24f))
        drawLine(car.bodyColor.c(), pA, pB, strokeWidth = max(1.2f, pr.pxPerMeter(car.surf(nl * u1, 24f)) * 0.045f))
    }
}

private fun DrawScope.drawCabBrowRibbon(
    pr: Projector,
    car: CarSpec,
    u0: Float,
    sL: Float,
    sR: Float,
    uLift: Float,
    col: Rgb,
) {
    val nl = car.noseLen
    val steps = 30
    val outer = ArrayList<Offset>()
    val inner = ArrayList<Offset>()
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        val s = lerp(sL, sR, t)
        val edge = (2f * t - 1f)
        val arch = 1f - edge * edge
        val uB = (u0 + uLift * (1f - arch) + 0.015f * arch).coerceAtLeast(0.03f)
        outer.add(pr.p(car.surf(nl * (uB - 0.012f), s)))
        inner.add(pr.p(car.surf(nl * (uB - 0.012f + 0.028f * sin(Math.PI.toFloat() * t)), s)))
    }
    val pts = ArrayList<Offset>()
    pts.addAll(outer)
    for (i in inner.size - 1 downTo 0) pts.add(inner[i])
    drawPath(polyPath(pts), col.c())
}

private fun DrawScope.drawEmuHeadlamp(
    pr: Projector,
    cam: Camera,
    car: CarSpec,
    lxC: Float,
    sC: Float,
    style: Int,
) {
    val n = car.normalAt(lxC, sC)
    val center3 = car.surf(lxC, sC)
    val vis = n.dot(cam.camPos - center3)
    if (vis <= 0.20f) return
    val dx: Float
    val ds: Float
    val shape: List<Pair<Float, Float>>
    when (style) {
        0 -> {
            dx = car.noseLen * 0.095f
            ds = 0.56f
            shape = listOf(-1f to 0.15f, -0.2f to -0.55f, 1f to -0.20f, 0.85f to 0.25f, -0.5f to 0.45f)
        }
        1 -> {
            dx = car.noseLen * 0.075f
            ds = 0.70f
            shape = listOf(-1f to 0f, -0.6f to -0.7f, 0.5f to -0.85f, 1f to 0f, 0.4f to 0.85f, -0.6f to 0.7f)
        }
        else -> {
            dx = car.noseLen * 0.08f
            ds = 0.75f
            shape = listOf(-1f to 0.45f, 0.6f to -0.75f, 1f to 0.35f)
        }
    }
    val outer = ArrayList<Offset>()
    val midRing = ArrayList<Offset>()
    val inner = ArrayList<Offset>()
    for ((fx, fs) in shape) {
        val lx = (lxC + fx * dx).coerceIn(car.noseLen * 0.06f, car.noseLen)
        outer.add(pr.p(car.surf(lx, sC + fs * ds)))
        midRing.add(pr.p(car.surf(lxC + fx * dx * 0.86f, sC + fs * ds * 0.80f)))
        inner.add(pr.p(car.surf(lxC + fx * dx * 0.62f, sC + fs * ds * 0.55f)))
    }
    drawPath(polyPath(outer), c8(0xFF26313E))
    drawPath(polyPath(midRing), c8(0xFFB8D6EA))
    drawPath(polyPath(inner), c8(0xFFFFFFFF))
}

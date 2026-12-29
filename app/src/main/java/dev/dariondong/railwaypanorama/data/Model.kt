package dev.dariondong.railwaypanorama.data

import dev.dariondong.railwaypanorama.util.DAY
import dev.dariondong.railwaypanorama.util.TZ
import dev.dariondong.railwaypanorama.util.bearing
import dev.dariondong.railwaypanorama.util.cst
import dev.dariondong.railwaypanorama.util.dateOfDayNum
import dev.dariondong.railwaypanorama.util.dayNumOf
import dev.dariondong.railwaypanorama.util.dayStartMs
import dev.dariondong.railwaypanorama.util.haversine
import dev.dariondong.railwaypanorama.util.weekdayOfDayNum
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min

data class Counts(
    val trains: Int,
    val drawable: Int,
    val stations: Int,
    val edges: Int,
    val segments: Int,
)

data class EdgeClassInfo(val id: Int, val key: String, val name: String, val desc: String)

data class Meta(
    val version: Int,
    val source: String,
    val generatedAt: String,
    val timezone: String,
    val dates: List<String>,
    val osmBase: String?,
    val bbox: DoubleArray,
    val edgeClasses: List<EdgeClassInfo>,
    val counts: Counts,
)

class Station(
    val i: Int,
    val name: String,
    val tele: String,
    val py: String,
    val abbr: String,
    val city: String,
    val lon: Double?,
    val lat: Double?,
    val flag: Int,
    val rank: Int,
)

class Edge(
    val start: Int,
    val n: Int,
    val cls: Int,
    val nameIdx: Int,
    val traffic: Int,
    val len: Double,
)

class Train(
    val ti: Int,
    val no: String,
    val code: String,
    val codes: String,
    val cls: Char,
    val days: BooleanArray,
    val st: IntArray,
    val arr: IntArray,
    val dep: IntArray,
    val dist: DoubleArray,
    val seg: IntArray,
    val anchors: IntArray,
    val drawable: Boolean,
    val t0: Double,
    val t1: Double,
    val start: Double,
    val end: Double,
) {
    val n: Int get() = st.size
}

class Polyline(val lons: DoubleArray, val lats: DoubleArray, val cum: DoubleArray) {
    val len: Double get() = if (cum.isEmpty()) 0.0 else cum[cum.size - 1]
}

data class TrainState(
    val lon: Double,
    val lat: Double,
    val bearing: Double,
    val moving: Boolean,
    val i: Int,
    val j: Int,
    val speed: Double,
    val d: Double,
)

data class Leg(
    val t: Train,
    val day: Int,
    val ka: Int,
    val kb: Int,
    val dep: Long,
    val arr: Long,
    val dur: Double,
    val km: Double?,
)

data class BoardRow(
    val t: Train,
    val k: Int,
    val day: Int,
    val arr: Long,
    val dep: Long,
    val ref: Long,
    val station: Int = -1,
)

data class TransferOption(
    val a: Leg,
    val b: Leg,
    val x: Int,
    val y: Int,
    val wait: Double,
    val dep: Long,
    val arr: Long,
    val dur: Double,
)

data class Place(
    val type: String,
    val name: String,
    val set: Set<Int>,
    val key: String,
) {
    val text: String get() = if (type == "city") name else name + "站"
}

class Model(
    val meta: Meta,
    val lineNames: List<String>,
    val edges: Array<Edge>,
    val edgeLons: FloatArray,
    val edgeLats: FloatArray,
    val edgeCum: FloatArray,
    val stations: List<Station>,
    val trains: List<Train>,
    val segs: Array<IntArray>,
) {
    val dates: List<String> = meta.dates
    val dayNums: IntArray = dates.map { dayNumOf(it) }.toIntArray()
    val dayIndex: HashMap<Int, Int> = HashMap<Int, Int>().also { m ->
        dayNums.forEachIndexed { i, d -> m[d] = i }
    }
    val trainsByDay: Array<IntArray>
    val maxSpanDays: Int
    val stationByName: HashMap<String, Station>
    val trainByCode: HashMap<String, MutableList<Train>>
    val stationStops: Array<LongArray>
    val stationTiers: IntArray
    val cityStations: Map<String, List<Int>>
    val searchCodes: List<String>
    private val segCache = ConcurrentHashMap<Int, Polyline>()

    init {
        val dayCount = IntArray(dayNums.size)
        trains.forEach { t -> for (di in t.days.indices) if (t.days[di]) dayCount[di]++ }
        val byDay = Array(dayNums.size) { IntArray(dayCount[it]) }
        val dayPos = IntArray(dayNums.size)
        trains.forEach { t ->
            for (di in t.days.indices) if (t.days[di]) byDay[di][dayPos[di]++] = t.ti
        }
        trainsByDay = byDay

        var maxT1 = 0.0
        trains.forEach { t -> maxT1 = max(maxT1, t.t1) }
        maxSpanDays = min(6, ceil(maxT1 / 1440.0).toInt())

        stationByName = HashMap(stations.size * 2)
        stations.forEach { stationByName[it.name] = it }

        trainByCode = HashMap(16000)
        trains.forEach { t ->
            for (c in t.codes.split('/')) {
                if (c.isEmpty()) continue
                trainByCode.getOrPut(c) { ArrayList(2) }.add(t)
            }
        }

        // Station -> (train, stop) index. Two primitive passes avoid hundreds of
        // thousands of boxed Longs and ArrayList growth while the app starts.
        val stopCount = IntArray(stations.size)
        trains.forEach { t ->
            for (k in 0 until t.n) {
                val si = t.st[k]
                if (si in stopCount.indices) stopCount[si]++
            }
        }
        val stopsByStation = Array(stations.size) { LongArray(stopCount[it]) }
        val stopPos = IntArray(stations.size)
        trains.forEach { t ->
            for (k in 0 until t.n) {
                val si = t.st[k]
                if (si in stopsByStation.indices) {
                    stopsByStation[si][stopPos[si]++] = (t.ti.toLong() shl 20) or k.toLong()
                }
            }
        }
        stationStops = stopsByStation

        // Tier by rank: top 40, next 180, next 680, rest (same as the web map).
        val located = stations.filter { it.lon != null && it.lat != null && it.flag != 0 }
        val sorted = located.sortedByDescending { it.rank }
        val tierMap = HashMap<Int, Int>()
        sorted.forEachIndexed { i, s ->
            tierMap[s.i] = if (i < 40) 1 else if (i < 220) 2 else if (i < 900) 3 else 4
        }
        stationTiers = IntArray(stations.size) { tierMap[it] ?: 0 }

        val cities = HashMap<String, MutableList<Int>>()
        stations.forEach { s ->
            if (s.city.isNotEmpty()) cities.getOrPut(s.city) { ArrayList() }.add(s.i)
        }
        cities.values.forEach { list -> list.sortByDescending { stations[it].rank } }
        cityStations = cities

        // Sort key is computed once per code; the old comparator compiled a
        // regular expression for every comparison and dominated startup time.
        searchCodes = trainByCode.keys.sortedBy { naturalSortKey(it) }
    }

    // ---------------- date mapping ----------------
    data class DayMap(val idx: Int, val exact: Boolean)

    fun mapDay(dayNum: Int): DayMap {
        val exact = dayIndex[dayNum]
        if (exact != null) return DayMap(exact, true)
        val wd = weekdayOfDayNum(dayNum)
        var best = -1
        var bestD = Double.MAX_VALUE
        dayNums.forEachIndexed { j, d ->
            val same = weekdayOfDayNum(d) == wd
            val score = abs(d - dayNum) + (if (same) 0 else 10000)
            if (score < bestD) {
                bestD = score.toDouble()
                best = j
            }
        }
        return DayMap(best, false)
    }

    fun runsOnDay(t: Train, dayNum: Int): Boolean {
        val m = mapDay(dayNum).idx
        return m >= 0 && t.days[m]
    }

    fun pickRunDay(t: Train, ms: Long): Int {
        val c = cst(ms)
        for (k in 0..maxSpanDays) {
            val d = c.dayNum - k
            val rel = c.minutes + k * 1440.0
            if (runsOnDay(t, d) && rel >= t.start && rel <= t.end) return d
        }
        if (runsOnDay(t, c.dayNum) && c.minutes < t.start) return c.dayNum
        for (k in 1..14) if (runsOnDay(t, c.dayNum + k)) return c.dayNum + k
        for (k in 0..14) if (runsOnDay(t, c.dayNum - k)) return c.dayNum - k
        return c.dayNum
    }

    /** All drawable trains in service at ms. Pass class filters indexed by [classIndex]. */
    fun forEachActiveRun(ms: Long, filters: BooleanArray?, action: (Train, Int, Double) -> Unit) {
        val c = cst(ms)
        val dayNum = c.dayNum
        val minutes = c.minutes
        for (k in 0..maxSpanDays) {
            val m = mapDay(dayNum - k)
            if (m.idx < 0) continue
            val rel = minutes + k * 1440.0
            for (ti in trainsByDay[m.idx]) {
                val t = trains[ti]
                if (!t.drawable || rel < t.t0 || rel > t.t1) continue
                if (filters != null && !filters[classIndex(t.cls)]) continue
                action(t, dayNum - k, rel)
            }
        }
    }

    // ---------------- geometry ----------------
    private fun edgePoint(e: Int, off: Double): DoubleArray {
        val E = edges[e]
        val end = E.start + E.n - 1
        if (off <= 0) return doubleArrayOf(edgeLons[E.start].toDouble(), edgeLats[E.start].toDouble())
        if (off >= E.len) return doubleArrayOf(edgeLons[end].toDouble(), edgeLats[end].toDouble())
        var lo = 0
        var hi = E.n - 1
        while (hi - lo > 1) {
            val m = (lo + hi) shr 1
            if (edgeCum[E.start + m] <= off) lo = m else hi = m
        }
        val c0 = edgeCum[E.start + lo].toDouble()
        val c1 = edgeCum[E.start + hi].toDouble()
        val s = c1 - c0
        val f = if (s > 0) (off - c0) / s else 0.0
        val x0 = edgeLons[E.start + lo].toDouble()
        val y0 = edgeLats[E.start + lo].toDouble()
        val x1 = edgeLons[E.start + hi].toDouble()
        val y1 = edgeLats[E.start + hi].toDouble()
        return doubleArrayOf(x0 + f * (x1 - x0), y0 + f * (y1 - y0))
    }

    fun segPolyline(ref: Int): Polyline {
        val i = abs(ref) - 1
        segCache[i]?.let { return it }
        val pl = decodeSeg(segs[i])
        segCache[i] = pl
        return pl
    }

    private fun decodeSeg(p: IntArray): Polyline {
        val lons = ArrayList<Double>()
        val lats = ArrayList<Double>()
        fun push(x: Double, y: Double) {
            val n = lons.size
            if (n > 0 && abs(lons[n - 1] - x) < 1e-9 && abs(lats[n - 1] - y) < 1e-9) return
            lons.add(x)
            lats.add(y)
        }
        if (p[0] == -1) {
            val a = stations[p[1]]
            val b = stations[p[2]]
            if (a.lon != null && a.lat != null && b.lon != null && b.lat != null) {
                push(a.lon, a.lat)
                push(b.lon, b.lat)
            }
        } else {
            val oA = p[0].toDouble()
            val oB = p[1].toDouble()
            val es = p.copyOfRange(2, p.size)
            fun piece(e: Int, from: Double, to: Double) {
                val E = edges[e]
                val p0 = edgePoint(e, from)
                push(p0[0], p0[1])
                if (to > from) {
                    for (k in 0 until E.n) {
                        val c = edgeCum[E.start + k].toDouble()
                        if (c > from && c < to) push(edgeLons[E.start + k].toDouble(), edgeLats[E.start + k].toDouble())
                    }
                } else {
                    for (k in E.n - 1 downTo 0) {
                        val c = edgeCum[E.start + k].toDouble()
                        if (c < from && c > to) push(edgeLons[E.start + k].toDouble(), edgeLats[E.start + k].toDouble())
                    }
                }
                val p1 = edgePoint(e, to)
                push(p1[0], p1[1])
            }
            if (es.size == 1) {
                piece(abs(es[0]) - 1, oA, oB)
            } else {
                es.forEachIndexed { i, se ->
                    val e = abs(se) - 1
                    val E = edges[e]
                    when {
                        i == 0 -> piece(e, oA, if (se > 0) E.len else 0.0)
                        i == es.size - 1 -> piece(e, if (se > 0) 0.0 else E.len, oB)
                        else -> piece(e, if (se > 0) 0.0 else E.len, if (se > 0) E.len else 0.0)
                    }
                }
            }
        }
        val n = lons.size
        val L = DoubleArray(n) { lons[it] }
        val T = DoubleArray(n) { lats[it] }
        val cum = DoubleArray(n)
        for (k in 1 until n) cum[k] = cum[k - 1] + haversine(L[k - 1], T[k - 1], L[k], T[k])
        return Polyline(L, T, cum)
    }

    private fun seek(cum: DoubleArray, off: Double): Int {
        val hiMax = cum.size - 1
        if (off <= 0) return 0
        if (off >= cum[hiMax]) return max(0, hiMax - 1)
        var lo = 0
        var hi = hiMax
        while (hi - lo > 1) {
            val m = (lo + hi) shr 1
            if (cum[m] <= off) lo = m else hi = m
        }
        return lo
    }

    fun locate(t: Train, d: Double): DoubleArray {
        val A = t.anchors
        var k = 0
        while (k < A.size - 2 && t.dist[A[k + 1]] <= d) k++
        val ref = t.seg[A[k]]
        val pl = segPolyline(ref)
        val segStart = t.dist[A[k]]
        val segEnd = t.dist[A[k + 1]]
        val span = segEnd - segStart
        var off = if (span > 0) ((d - segStart) / span) * pl.len else 0.0
        off = max(0.0, min(pl.len, off))
        if (ref < 0) off = pl.len - off
        val i = seek(pl.cum, off)
        val j = min(i + 1, pl.lons.size - 1)
        val s = pl.cum[j] - pl.cum[i]
        val f = if (s > 0) (off - pl.cum[i]) / s else 0.0
        val lon = pl.lons[i] + f * (pl.lons[j] - pl.lons[i])
        val lat = pl.lats[i] + f * (pl.lats[j] - pl.lats[i])
        var b = if (j > i) bearing(pl.lons[i], pl.lats[i], pl.lons[j], pl.lats[j]) else 0.0
        if (ref < 0) b = (b + 180) % 360
        return doubleArrayOf(lon, lat, b)
    }

    fun state(t: Train, rel: Double): TrainState? {
        if (!t.drawable || rel < t.t0 || rel > t.t1) return null
        val arr = t.arr
        val dep = t.dep
        val dist = t.dist
        var lo = 0
        var hi = t.n - 1
        while (lo < hi) {
            val m = (lo + hi + 1) shr 1
            if (arr[m] <= rel) lo = m else hi = m - 1
        }
        var i = lo
        if (arr[i] > rel) i = 0
        var d: Double
        var moving = false
        var speed = 0.0
        var j = i
        if (rel <= dep[i] || i == t.n - 1) {
            d = dist[i]
        } else {
            j = i + 1
            while (j < t.n - 1 && dist[j] < 0) j++
            var a = i
            while (a > 0 && dist[a] < 0) a--
            val T = (arr[j] - dep[i]).toDouble()
            val D = dist[j] - dist[a]
            val f = if (T > 0) (rel - dep[i]) / T else 1.0
            val acc = min(0.3, (ACCEL_MIN[t.cls] ?: 2.0) / max(T, 1.0))
            val vmax = 1 / (1 - acc)
            val s: Double
            val v: Double
            if (f < acc) {
                s = (0.5 * vmax * f * f) / acc
                v = (vmax * f) / acc
            } else if (f <= 1 - acc) {
                s = 0.5 * vmax * acc + vmax * (f - acc)
                v = vmax
            } else {
                s = 1 - (0.5 * vmax * (1 - f) * (1 - f)) / acc
                v = (vmax * (1 - f)) / acc
            }
            d = dist[a] + s * D
            moving = true
            speed = if (T > 0) (v * D) / 1000 / (T / 60) else 0.0
        }
        if (d < 0) return null
        val p = locate(t, d)
        return TrainState(p[0], p[1], p[2], moving, i, j, speed, d)
    }

    fun routeCoords(t: Train): Pair<DoubleArray, DoubleArray> {
        val lons = ArrayList<Double>()
        val lats = ArrayList<Double>()
        if (!t.drawable) return Pair(DoubleArray(0), DoubleArray(0))
        val A = t.anchors
        for (k in 0 until A.size - 1) {
            val ref = t.seg[A[k]]
            val pl = segPolyline(ref)
            val n = pl.lons.size
            for (q in 0 until n) {
                val idx = if (ref > 0) q else n - 1 - q
                if (lons.isNotEmpty() && q == 0) continue
                lons.add(pl.lons[idx])
                lats.add(pl.lats[idx])
            }
        }
        return Pair(lons.toDoubleArray(), lats.toDoubleArray())
    }

    // ---------------- station boards / OD ----------------
    fun stopsAt(set: Set<Int>): HashMap<Int, IntArray> {
        val m = HashMap<Int, ArrayList<Int>>()
        for (si in set) {
            for (v in stationStops[si]) {
                val ti = (v shr 20).toInt()
                val k = (v and 0xFFFFF).toInt()
                m.getOrPut(ti) { ArrayList() }.add(k)
            }
        }
        val out = HashMap<Int, IntArray>()
        for ((ti, a) in m) out[ti] = a.sorted().toIntArray()
        return out
    }

    fun leg(t: Train, day: Int, ka: Int, kb: Int): Leg {
        val base = dayStartMs(day)
        val dep = base + t.dep[ka] * 60000L
        val arr = base + t.arr[kb] * 60000L
        val km = if (t.dist[ka] >= 0 && t.dist[kb] >= 0) (t.dist[kb] - t.dist[ka]) / 1000 else null
        return Leg(t, day, ka, kb, dep, arr, (arr - dep) / 60000.0, km)
    }

    fun queryDirect(fromSet: Set<Int>, toSet: Set<Int>, dayNum: Int): List<Leg> {
        val toIdx = stopsAt(toSet)
        val best = HashMap<Long, Leg>()
        for (si in fromSet) {
            for (v in stationStops[si]) {
                val ti = (v shr 20).toInt()
                val ka = (v and 0xFFFFF).toInt()
                val ks = toIdx[ti] ?: continue
                val t = trains[ti]
                if (ka >= t.n - 1) continue
                val kb = ks.firstOrNull { it > ka } ?: continue
                val day = dayNum - floor(t.dep[ka] / 1440.0).toInt()
                if (!runsOnDay(t, day)) continue
                val r = leg(t, day, ka, kb)
                val key = (ti.toLong() shl 32) or (day.toLong() and 0xffffffffL)
                val cur = best[key]
                if (cur == null || r.dur < cur.dur) best[key] = r
            }
        }
        return best.values.sortedWith(compareBy<Leg> { it.dep }.thenBy { it.arr })
    }

    private class BestX(
        val aTi: Int,
        val aDay: Int,
        val aKa: Int,
        val aKx: Int,
        val bTi: Int,
        val bDay: Int,
        val bK2: Int,
        val bKb: Int,
        val x: Int,
        val y: Int,
        val arr: Long,
        val score: Int,
    )

    fun queryTransfer(
        fromSet: Set<Int>,
        toSet: Set<Int>,
        dayNum: Int,
        minWait: Int = 20,
        minWaitCity: Int = 90,
        maxWait: Int = 360,
        minRank: Int = 20,
        limit: Int = 20,
    ): List<TransferOption> {
        val toIdx = stopsAt(toSet)
        val fromIdx = stopsAt(fromSet)
        val rankOf: (Int) -> Int = { stations[it].rank }
        val byFirst = HashMap<Long, BestX>()
        for (si in fromSet) {
            for (vv in stationStops[si]) {
                val ti1 = (vv shr 20).toInt()
                val ka = (vv and 0xFFFFF).toInt()
                val t1 = trains[ti1]
                if (ka >= t1.n - 1) continue
                val ks1 = toIdx[ti1]
                if (ks1 != null && ks1.any { it > ka }) continue
                val d1 = dayNum - floor(t1.dep[ka] / 1440.0).toInt()
                if (!runsOnDay(t1, d1)) continue
                val base1 = dayStartMs(d1)
                val key1 = (ti1.toLong() shl 32) or (d1.toLong() and 0xffffffffL)
                var best = byFirst[key1]
                for (kx in ka + 1 until t1.n) {
                    val x = t1.st[kx]
                    if (x in fromSet || x in toSet || rankOf(x) < minRank) continue
                    val arrX = base1 + t1.arr[kx] * 60000L
                    val city = stations[x].city
                    val ys: List<Int> = if (city.isNotEmpty() && cityStations.containsKey(city)) {
                        cityStations[city]!!.filter { y ->
                            y == x || (rankOf(y) >= minRank && y !in fromSet && y !in toSet)
                        }
                    } else listOf(x)
                    for (y in ys) {
                        val lo = arrX + (if (y == x) minWait else minWaitCity).toLong() * 60000L
                        val hi = arrX + maxWait.toLong() * 60000L
                        for (v2 in stationStops[y]) {
                            val ti2 = (v2 shr 20).toInt()
                            if (ti2 == ti1) continue
                            val k2 = (v2 and 0xFFFFF).toInt()
                            val ks = toIdx[ti2] ?: continue
                            val t2 = trains[ti2]
                            if (k2 >= t2.n - 1) continue
                            val kb = ks.firstOrNull { it > k2 } ?: continue
                            if (fromIdx[ti2]?.any { it < k2 } == true) continue
                            val off = t2.dep[k2] * 60000L
                            val dA = ceil((lo - off + TZ) / DAY.toDouble()).toInt()
                            val dB = floor((hi - off + TZ) / DAY.toDouble()).toInt()
                            for (d2 in dA..dB) {
                                if (!runsOnDay(t2, d2)) continue
                                val arrB = dayStartMs(d2) + t2.arr[kb] * 60000L
                                val score = (if (y == x) 1_000_000 else 0) + rankOf(y)
                                if (best == null || arrB < best.arr || (arrB == best.arr && score > best.score)) {
                                    best = BestX(ti1, d1, ka, kx, ti2, d2, k2, kb, x, y, arrB, score)
                                }
                                break
                            }
                        }
                    }
                }
                if (best != null) byFirst[key1] = best
            }
        }
        val opts = byFirst.values.map { o ->
            val a = leg(trains[o.aTi], o.aDay, o.aKa, o.aKx)
            val b = leg(trains[o.bTi], o.bDay, o.bK2, o.bKb)
            TransferOption(a, b, o.x, o.y, (b.dep - a.arr) / 60000.0, a.dep, b.arr, (b.arr - a.dep) / 60000.0)
        }
        val sorted = opts.sortedWith(compareByDescending<TransferOption> { it.dep }.thenBy { it.arr })
        val kept = ArrayList<TransferOption>()
        var minArr = Long.MAX_VALUE
        for (o in sorted) {
            if (o.arr < minArr) {
                kept.add(o)
                minArr = o.arr
            }
        }
        if (kept.isEmpty()) return emptyList()
        val fastest = kept.minOf { it.dur }
        val filtered = kept.filter { it.dur <= fastest * 1.3 + 120 }
        val limited = if (filtered.size > limit) filtered.sortedBy { it.dur }.take(limit) else filtered
        return limited.sortedWith(compareBy<TransferOption> { it.dep })
    }

    fun transferOptions(fromSet: Set<Int>, toSet: Set<Int>, dayNum: Int): List<TransferOption> {
        val r = queryTransfer(fromSet, toSet, dayNum)
        return if (r.size >= 3) r else queryTransfer(fromSet, toSet, dayNum, maxWait = 1200)
    }

    // ---------------- search ----------------
    fun isCity(name: String): Boolean = (cityStations[name]?.size ?: 0) > 1

    fun stationPlace(i: Int): Place = Place("station", stations[i].name, setOf(i), "S:${stations[i].name}")

    fun cityPlace(name: String): Place = Place("city", name, cityStations[name]?.toSet() ?: emptySet(), "C:$name")

    fun stationMatches(q: String): List<Pair<Station, Double>> {
        val Q = q.uppercase()
        val ql = q.lowercase()
        val qn = if (q.length > 1) q.removeSuffix("站") else q
        val out = ArrayList<Pair<Station, Double>>()
        for (s in stations) {
            var score = -1.0
            if (s.name == qn) score = 100.0
            else if (s.name.startsWith(qn)) score = 80.0
            else if (s.name.contains(qn)) score = 60.0
            else if (s.tele.isNotEmpty() && s.tele == Q) score = 90.0
            else if (s.abbr.isNotEmpty() && s.abbr.startsWith(ql) && ql.length >= 2) score = 50.0
            else if (s.py.isNotEmpty() && s.py.startsWith(ql) && ql.length >= 2) score = 45.0
            if (score >= 0) out.add(s to (score + min(19.0, log2(1.0 + s.rank) * 2)))
        }
        return out.sortedByDescending { it.second }
    }

    fun resolvePlaceExact(text: String): Place? {
        val q = text.trim().replace(Regex("[（(].*$"), "").trim()
        if (q.isEmpty()) return null
        val bare = q.removeSuffix("站")
        if (q.length > 1 && q.endsWith("站") && stationByName.containsKey(bare)) {
            return stationPlace(stationByName[bare]!!.i)
        }
        if (isCity(q)) return cityPlace(q)
        stationByName[q]?.let { return stationPlace(it.i) }
        val lq = q.lowercase()
        val uq = q.uppercase()
        val s = stations.firstOrNull { it.tele == uq }
            ?: stations.firstOrNull { it.abbr == lq || it.py == lq }
        return s?.let { stationPlace(it.i) }
    }

    fun resolvePlace(text: String): Place? = resolvePlaceExact(text) ?: placeCandidates(text, 1).firstOrNull()?.first

    fun placeCandidates(text: String, limit: Int = 8): List<Pair<Place, Double>> {
        val q = text.trim().replace(Regex("[（(].*$"), "").trim()
        if (q.isEmpty()) return emptyList()
        val lq = q.lowercase()
        val out = ArrayList<Pair<Place, Double>>()
        for ((name, list) in cityStations) {
            if (list.size < 2) continue
            val s0 = stationByName[name]
            var score = -1.0
            if (name == q) score = 130.0
            else if (name.startsWith(q)) score = 95.0
            else if (s0 != null && lq.length >= 2 && ((s0.py.isNotEmpty() && s0.py.startsWith(lq)) || (s0.abbr.isNotEmpty() && s0.abbr.startsWith(lq)))) score = 75.0
            if (score >= 0) {
                val sumRank = list.sumOf { stations[it].rank }
                out.add(cityPlace(name) to (score + min(19.0, log2(1.0 + sumRank))))
            }
        }
        for ((s, score) in stationMatches(q).take(12)) out.add(stationPlace(s.i) to score)
        out.sortByDescending { it.second }
        return out.take(limit)
    }

    companion object {
        const val DAY_MS = DAY
        val ACCEL_MIN = mapOf(
            'G' to 4.0, 'C' to 3.0, 'D' to 3.5, 'Z' to 3.0, 'T' to 3.0, 'K' to 2.5,
        )
        val CLASS_ORDER = charArrayOf('G', 'D', 'C', 'Z', 'T', 'K', 'O', 'S', 'Y', 'L')
        private val CLASS_INDEX = HashMap<Char, Int>().also { m ->
            CLASS_ORDER.forEachIndexed { i, c -> m[c] = i }
        }
        fun classIndex(c: Char): Int = CLASS_INDEX[c] ?: 6
    }
}

/** Sort key for train codes: natural numeric ordering with padded digit runs. */
fun naturalSortKey(s: String): String {
    val sb = StringBuilder(s.length + 8)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c.isDigit()) {
            var j = i
            while (j < s.length && s[j].isDigit()) j++
            val digits = s.substring(i, j).trimStart('0').ifEmpty { "0" }
            sb.append(digits.padStart(10, '0'))
            i = j
        } else {
            sb.append(c)
            i++
        }
    }
    return sb.toString()
}

fun naturalCompare(a: String, b: String): Int = naturalSortKey(a).compareTo(naturalSortKey(b))

// Used by callers that need the generated date label.
fun dateLabel(dayNum: Int): String = dateOfDayNum(dayNum)

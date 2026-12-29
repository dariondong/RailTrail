package dev.dariondong.railtrail.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import dev.dariondong.railtrail.util.haversine
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import kotlin.math.abs

/** Loads the bundled snapshot. The factory allows the app to use assets and tests to use files. */
object DataLoader {
    const val FILES_FOR_LOADING = 5

    private class FloatList(initial: Int = 1 shl 16) {
        var data = FloatArray(initial)
        var size = 0
        fun add(v: Float) {
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = v
        }
        fun toArray(): FloatArray = data.copyOf(size)
    }

    private class IntList(initial: Int = 32) {
        var data = IntArray(initial)
        var size = 0
        fun add(v: Int) {
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = v
        }
        fun toArray(): IntArray = data.copyOf(size)
    }

    private fun reader(open: (String) -> InputStream, name: String): JsonReader =
        JsonReader(InputStreamReader(open(name), StandardCharsets.UTF_8))

    private fun readStringArray(r: JsonReader): List<String> {
        val out = ArrayList<String>()
        r.beginArray()
        while (r.hasNext()) out.add(r.nextString())
        r.endArray()
        return out
    }

    private fun readIntArray(r: JsonReader): IntArray {
        val out = IntList()
        r.beginArray()
        while (r.hasNext()) out.add(r.nextInt())
        r.endArray()
        return out.toArray()
    }

    private fun optString(o: JsonObject, key: String): String {
        val e = o.get(key) ?: return ""
        return if (e.isJsonNull) "" else e.asString
    }

    private fun optInt(o: JsonObject, key: String, default: Int): Int {
        val e = o.get(key) ?: return default
        return if (e.isJsonNull) default else e.asInt
    }

    fun loadModel(open: (String) -> InputStream, onProgress: (String) -> Unit = {}): Model {
        onProgress("读取数据说明…")
        val meta: Meta
        reader(open, "meta.json").use { r ->
            val root = JsonParser.parseReader(r).asJsonObject
            val dates = root.getAsJsonArray("dates").map { it.asString }
            val counts = root.getAsJsonObject("counts")
            val edgeClasses = ArrayList<EdgeClassInfo>()
            root.getAsJsonArray("edgeClasses")?.forEach { e ->
                val o = e.asJsonObject
                edgeClasses.add(
                    EdgeClassInfo(
                        optInt(o, "id", edgeClasses.size),
                        optString(o, "key"),
                        optString(o, "name"),
                        optString(o, "desc"),
                    )
                )
            }
            val bbox = root.getAsJsonArray("bbox")?.map { it.asDouble }?.toDoubleArray() ?: DoubleArray(0)
            meta = Meta(
                version = optInt(root, "version", 1),
                source = optString(root, "source"),
                generatedAt = optString(root, "generatedAt"),
                timezone = optString(root, "timezone"),
                dates = dates,
                osmBase = root.get("osmBase")?.takeIf { !it.isJsonNull }?.asString,
                bbox = bbox,
                edgeClasses = edgeClasses,
                counts = Counts(
                    trains = optInt(counts, "trains", 0),
                    drawable = optInt(counts, "drawable", 0),
                    stations = optInt(counts, "stations", 0),
                    edges = optInt(counts, "edges", 0),
                    segments = optInt(counts, "segments", 0),
                ),
            )
        }

        onProgress("读取铁路网…")
        var lineNames: List<String> = emptyList()
        val edgeList = ArrayList<Edge>(80000)
        val lons = FloatList(1 shl 20)
        val lats = FloatList(1 shl 20)
        val cum = FloatList(1 shl 20)
        reader(open, "network.json").use { r ->
            r.beginObject()
            var q = 100000L
            while (r.hasNext()) {
                when (r.nextName()) {
                    "q" -> q = r.nextLong()
                    "names" -> lineNames = readStringArray(r)
                    "edges" -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            r.beginArray()
                            val cls = r.nextInt()
                            val nameIdx = r.nextInt()
                            val traffic = r.nextInt()
                            val start = lons.size
                            var x = 0L
                            var y = 0L
                            var n = 0
                            var prevLon = 0.0
                            var prevLat = 0.0
                            var localCum = 0.0
                            while (r.hasNext()) {
                                x += r.nextInt().toLong()
                                y += r.nextInt().toLong()
                                val lon = x.toDouble() / q.toDouble()
                                val lat = y.toDouble() / q.toDouble()
                                if (n > 0) localCum += haversine(prevLon, prevLat, lon, lat)
                                lons.add(lon.toFloat())
                                lats.add(lat.toFloat())
                                cum.add(localCum.toFloat())
                                prevLon = lon
                                prevLat = lat
                                n++
                            }
                            r.endArray()
                            edgeList.add(Edge(start, n, cls, nameIdx, traffic, localCum))
                        }
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
            }
        }
        val edges = edgeList.toTypedArray()
        val edgeLons = lons.toArray()
        val edgeLats = lats.toArray()
        val edgeCum = cum.toArray()

        onProgress("读取车站…")
        val stations = ArrayList<Station>(4000)
        reader(open, "stations.json").use { r ->
            val root = JsonParser.parseReader(r).asJsonObject
            val fields = root.getAsJsonArray("fields").map { it.asString }
            val fi = fields.withIndex().associate { it.value to it.index }
            root.getAsJsonArray("rows").forEachIndexed { i, e ->
                val row = e.asJsonArray
                fun str(name: String): String {
                    val idx = fi[name] ?: return ""
                    val v: JsonElement = row.get(idx)
                    return if (v.isJsonNull) "" else v.asString
                }
                fun dbl(name: String): Double? {
                    val idx = fi[name] ?: return null
                    val v: JsonElement = row.get(idx)
                    return if (v.isJsonNull) null else v.asDouble
                }
                fun int(name: String, d: Int = 0): Int {
                    val idx = fi[name] ?: return d
                    val v: JsonElement = row.get(idx)
                    return if (v.isJsonNull) d else v.asInt
                }
                stations.add(
                    Station(
                        i = i,
                        name = str("name"),
                        tele = str("tele"),
                        py = str("py"),
                        abbr = str("abbr"),
                        city = str("city"),
                        lon = dbl("x")?.div(1e5),
                        lat = dbl("y")?.div(1e5),
                        flag = int("flag"),
                        rank = int("rank"),
                    )
                )
            }
        }

        onProgress("读取车次时刻…")
        val trains = ArrayList<Train>(14000)
        reader(open, "trains.json").use { r ->
            r.beginObject()
            var fields: List<String> = emptyList()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "fields" -> fields = readStringArray(r)
                    "stopFields" -> r.skipValue()
                    "rows" -> {
                        r.beginArray()
                        var ti = 0
                        while (r.hasNext()) {
                            r.beginArray()
                            var no = ""
                            var code = ""
                            var codes = ""
                            var cls = "O"
                            var days = IntArray(0)
                            var stops = IntArray(0)
                            for (f in fields) {
                                when (f) {
                                    "no" -> no = r.nextString()
                                    "code" -> code = r.nextString()
                                    "codes" -> codes = if (r.peek() != com.google.gson.stream.JsonToken.NULL) r.nextString() else { r.nextNull(); "" }
                                    "cls" -> cls = r.nextString()
                                    "days" -> days = readIntArray(r)
                                    "stops" -> stops = readIntArray(r)
                                    else -> r.skipValue()
                                }
                            }
                            r.endArray()
                            trains.add(buildTrain(ti, no, code, if (codes.isEmpty()) code else codes, cls, days, stops, meta.dates.size))
                            ti++
                        }
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
            }
        }

        onProgress("读取列车径路…")
        val segs = ArrayList<IntArray>(14000)
        reader(open, "paths.json").use { r ->
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "enc" -> r.skipValue()
                    "segs" -> {
                        r.beginArray()
                        while (r.hasNext()) segs.add(decodePath(readIntArray(r)))
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
            }
        }

        onProgress("构建索引…")
        return Model(
            meta = meta,
            lineNames = lineNames,
            edges = edges,
            edgeLons = edgeLons,
            edgeLats = edgeLats,
            edgeCum = edgeCum,
            stations = stations,
            trains = trains,
            segs = segs.toTypedArray(),
        )
    }

    private fun buildTrain(
        ti: Int,
        no: String,
        code: String,
        codes: String,
        cls: String,
        daysRaw: IntArray,
        stops: IntArray,
        dateCount: Int,
    ): Train {
        val n = stops.size / 5
        val st = IntArray(n)
        val arr = IntArray(n)
        val dep = IntArray(n)
        val dist = DoubleArray(n)
        val seg = IntArray(n)
        for (k in 0 until n) {
            st[k] = stops[5 * k]
            arr[k] = stops[5 * k + 1]
            dep[k] = stops[5 * k + 2]
            dist[k] = if (stops[5 * k + 3] < 0) -1.0 else stops[5 * k + 3] * 10.0
            seg[k] = stops[5 * k + 4]
        }
        val anchorsList = ArrayList<Int>()
        for (k in 0 until n) if (seg[k] != 0) anchorsList.add(k)
        if (anchorsList.isNotEmpty()) {
            var last = -1
            for (k in n - 1 downTo 0) {
                if (dist[k] >= 0) {
                    last = k
                    break
                }
            }
            if (last > anchorsList[anchorsList.size - 1]) anchorsList.add(last) else anchorsList.clear()
        }
        val anchors = anchorsList.toIntArray()
        val drawable = anchors.size >= 2
        val t0 = if (drawable) dep[anchors[0]].toDouble() else dep[0].toDouble()
        val t1 = if (drawable) arr[anchors[anchors.size - 1]].toDouble() else arr[n - 1].toDouble()
        val days = BooleanArray(dateCount)
        for (d in daysRaw) if (d in 0 until dateCount) days[d] = true
        return Train(
            ti = ti,
            no = no,
            code = code,
            codes = codes,
            cls = if (cls.isEmpty()) 'O' else cls[0],
            days = days,
            st = st,
            arr = arr,
            dep = dep,
            dist = dist,
            seg = seg,
            anchors = anchors,
            drawable = drawable,
            t0 = t0,
            t1 = t1,
            start = dep[0].toDouble(),
            end = arr[n - 1].toDouble(),
        )
    }

    fun decodePath(p: IntArray): IntArray {
        if (p.isEmpty() || p[0] == -1) return p
        val out = IntArray(p.size)
        out[0] = p[0]
        out[1] = p[1]
        out[2] = p[2]
        var prev = abs(p[2])
        var o = 3
        for (i in 3 until p.size) {
            val v = p[i]
            val neg = v and 1
            val z = v ushr 1
            val d = if ((z and 1) == 1) -(z + 1) / 2 else z / 2
            prev += d
            out[o++] = if (neg == 1) -prev else prev
        }
        return out
    }
}

// ---------------- basemap ----------------
data class MapPoly(val rings: List<FloatArray>)

data class MapLine(val coords: FloatArray)

data class MapLabel(val name: String, val lon: Float, val lat: Float, val rank: Int)

class Basemap(
    val land: List<MapPoly>,
    val provinces: List<MapPoly>,
    val lakes: List<MapPoly>,
    val rivers: List<MapLine>,
    val provinceLines: List<MapLine>,
    val nationLines: List<MapLine>,
    val dashLines: List<MapLine>,
    val cities: List<MapLabel>,
    val provinceLabels: List<MapLabel>,
)

object BasemapLoader {
    private fun parse(open: (String) -> InputStream, name: String): JsonObject? {
        return try {
            reader(open, name).use { r -> JsonParser.parseReader(r).asJsonObject }
        } catch (e: Exception) {
            null
        }
    }

    private fun reader(open: (String) -> InputStream, name: String): JsonReader =
        JsonReader(InputStreamReader(open(name), StandardCharsets.UTF_8))

    private fun coordsToFloats(a: JsonArray): FloatArray {
        val out = FloatArray(a.size() * 2)
        var i = 0
        a.forEach { p ->
            val pair = p.asJsonArray
            out[i++] = pair.get(0).asFloat
            out[i++] = pair.get(1).asFloat
        }
        return out
    }

    private fun parseGeometry(
        geom: JsonObject,
        polys: MutableList<MapPoly>?,
        lines: MutableList<MapLine>?,
        labels: MutableList<MapLabel>?,
        props: JsonObject?,
    ) {
        val type = geom.get("type")?.asString ?: return
        val c = geom.get("coordinates")
        when (type) {
            "Polygon" -> if (polys != null && c != null) {
                val rings = c.asJsonArray.map { coordsToFloats(it.asJsonArray) }
                polys.add(MapPoly(rings))
            }
            "MultiPolygon" -> if (polys != null && c != null) {
                c.asJsonArray.forEach { poly ->
                    val rings = poly.asJsonArray.map { coordsToFloats(it.asJsonArray) }
                    polys.add(MapPoly(rings))
                }
            }
            "LineString" -> if (lines != null && c != null) lines.add(MapLine(coordsToFloats(c.asJsonArray)))
            "MultiLineString" -> if (lines != null && c != null) {
                c.asJsonArray.forEach { line -> lines.add(MapLine(coordsToFloats(line.asJsonArray))) }
            }
            "Point" -> if (labels != null && c != null) {
                val pair = c.asJsonArray
                val name = props?.get("name")?.takeIf { !it.isJsonNull }?.asString ?: ""
                val rank = props?.get("rank")?.takeIf { !it.isJsonNull }?.asInt ?: 4
                labels.add(MapLabel(name, pair.get(0).asFloat, pair.get(1).asFloat, rank))
            }
            "GeometryCollection" -> {
                geom.getAsJsonArray("geometries")?.forEach { g ->
                    parseGeometry(g.asJsonObject, polys, lines, labels, props)
                }
            }
        }
    }

    private fun parseCollection(
        root: JsonObject?,
        polys: MutableList<MapPoly>?,
        lines: MutableList<MapLine>?,
        labels: MutableList<MapLabel>?,
    ) {
        if (root == null) return
        when (root.get("type")?.asString) {
            "FeatureCollection" -> root.getAsJsonArray("features")?.forEach { f ->
                val fo = f.asJsonObject
                val geom = fo.getAsJsonObject("geometry") ?: return@forEach
                parseGeometry(geom, polys, lines, labels, fo.getAsJsonObject("properties"))
            }
            "GeometryCollection" -> root.getAsJsonArray("geometries")?.forEach { g ->
                parseGeometry(g.asJsonObject, polys, lines, labels, null)
            }
        }
    }

    fun load(open: (String) -> InputStream): Basemap {
        val land = ArrayList<MapPoly>()
        val provinces = ArrayList<MapPoly>()
        val lakes = ArrayList<MapPoly>()
        val rivers = ArrayList<MapLine>()
        val provinceLines = ArrayList<MapLine>()
        val nationLines = ArrayList<MapLine>()
        val dashLines = ArrayList<MapLine>()
        val cities = ArrayList<MapLabel>()
        val provinceLabels = ArrayList<MapLabel>()

        parseCollection(parse(open, "basemap/land.json"), land, null, null)
        parseCollection(parse(open, "basemap/provinces.json"), provinces, null, null)
        parseCollection(parse(open, "basemap/lakes.json"), lakes, null, null)
        parseCollection(parse(open, "basemap/rivers.json"), null, rivers, null)
        parseCollection(parse(open, "basemap/province-lines.json"), null, provinceLines, null)
        parseCollection(parse(open, "basemap/nation-line.json"), null, nationLines, null)
        parseCollection(parse(open, "basemap/dashline.json"), null, dashLines, null)
        parseCollection(parse(open, "basemap/cities.json"), null, null, cities)
        parseCollection(parse(open, "basemap/province-labels.json"), null, null, provinceLabels)

        return Basemap(
            land = land,
            provinces = provinces,
            lakes = lakes,
            rivers = rivers,
            provinceLines = provinceLines,
            nationLines = nationLines,
            dashLines = dashLines,
            cities = cities,
            provinceLabels = provinceLabels,
        )
    }
}

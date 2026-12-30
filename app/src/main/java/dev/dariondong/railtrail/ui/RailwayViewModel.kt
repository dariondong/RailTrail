package dev.dariondong.railtrail.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.dariondong.railtrail.data.AppUpdate
import dev.dariondong.railtrail.data.Basemap
import dev.dariondong.railtrail.data.BasemapLoader
import dev.dariondong.railtrail.data.DataLoader
import dev.dariondong.railtrail.data.DataUpdater
import dev.dariondong.railtrail.data.JourneyStore
import dev.dariondong.railtrail.data.JourneySubscription
import dev.dariondong.railtrail.data.Leg
import dev.dariondong.railtrail.data.Model
import dev.dariondong.railtrail.data.ModelRepo
import dev.dariondong.railtrail.data.Place
import dev.dariondong.railtrail.data.ProfileStore
import dev.dariondong.railtrail.data.Train
import dev.dariondong.railtrail.data.TrainState
import dev.dariondong.railtrail.data.TrainSubscription
import dev.dariondong.railtrail.data.SubscriptionStore
import dev.dariondong.railtrail.data.TransferOption
import dev.dariondong.railtrail.SubscriptionNotifier
import dev.dariondong.railtrail.util.cst
import dev.dariondong.railtrail.util.dayNumOf
import dev.dariondong.railtrail.util.dayStartMs
import dev.dariondong.railtrail.util.haversine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min

class FrameData(initialCapacity: Int = 16000) {
    var n = 0
    var capacity = initialCapacity
    var trains = arrayOfNulls<Train>(initialCapacity)
    var days = IntArray(initialCapacity)
    var rels = DoubleArray(initialCapacity)
    var lons = DoubleArray(initialCapacity)
    var lats = DoubleArray(initialCapacity)
    var bearings = DoubleArray(initialCapacity)
    var stateI = IntArray(initialCapacity)
    var stateJ = IntArray(initialCapacity)
    var moving = BooleanArray(initialCapacity)
    var speeds = DoubleArray(initialCapacity)
    var dists = DoubleArray(initialCapacity)
    val counts = IntArray(Model.CLASS_ORDER.size)

    fun ensure(extra: Int) {
        if (n + extra <= capacity) return
        var cap = capacity
        while (cap < n + extra) cap *= 2
        trains = trains.copyOf(cap)
        days = days.copyOf(cap)
        rels = rels.copyOf(cap)
        lons = lons.copyOf(cap)
        lats = lats.copyOf(cap)
        bearings = bearings.copyOf(cap)
        stateI = stateI.copyOf(cap)
        stateJ = stateJ.copyOf(cap)
        moving = moving.copyOf(cap)
        speeds = speeds.copyOf(cap)
        dists = dists.copyOf(cap)
        capacity = cap
    }
}

data class OdState(
    val open: Boolean = false,
    val from: Place? = null,
    val to: Place? = null,
    val day: Int? = null,
    val direct: List<Leg>? = null,
    val xfer: List<TransferOption>? = null,
    val xferShown: Boolean = false,
    val filter: String = "all",
    val sort: String = "dep",
    val loading: Boolean = false,
    val transferring: Boolean = false,
    val xferSort: String = "dep",
    val xferSameStation: Boolean = false,
    val resultTab: String = "direct",
)

sealed interface SearchItem {
    data class SearchTrain(val t: Train, val todayRuns: Boolean) : SearchItem
    data class SearchStation(val s: dev.dariondong.railtrail.data.Station) : SearchItem
    data class SearchOd(val a: Place, val b: Place) : SearchItem
}

class RailwayViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("rp", 0)
    private val density = application.resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())

    var loading by mutableStateOf(true)
    var loadingText by mutableStateOf("正在加载 12 MB 路网与时刻数据…")
    var error by mutableStateOf<String?>(null)
    var model by mutableStateOf<Model?>(null)
    var basemap by mutableStateOf<Basemap?>(null)

    var theme by mutableStateOf(if (prefs.getString("theme", "light") == "dark") RpTheme.DARK else RpTheme.LIGHT)
    var fontScale by mutableStateOf(prefs.getFloat("fontScale", 1f).coerceIn(0.85f, 1.35f))
    var traffic by mutableStateOf(false)
    var labels by mutableStateOf(prefs.getBoolean("labels", true))
    var filters by mutableStateOf(BooleanArray(Model.CLASS_ORDER.size) { true })
    var statsExpanded by mutableStateOf(false)

    var camera by mutableStateOf(MapCamera())
    var viewportW by mutableStateOf(0)
    var viewportH by mutableStateOf(0)
    private var initialFitDone = false

    var timeMs by mutableStateOf(System.currentTimeMillis())
    private var currentT = System.currentTimeMillis()
    var playing by mutableStateOf(true)
    var speed by mutableStateOf(1)
    var live by mutableStateOf(true)
    var follow by mutableStateOf(false)
    var clockMode by mutableStateOf(false)
    var playbackSpeed by mutableStateOf(240)
    var playbackOf by mutableStateOf<Train?>(null)

    var homePlace by mutableStateOf<Place?>(null)
    var mapActive by mutableStateOf(false)

    var selectedTrain by mutableStateOf<Train?>(null)
    var selectedDay by mutableStateOf(0)
    var selectedLeg by mutableStateOf<IntArray?>(null)
    var selectedStation by mutableStateOf<Int?>(null)
    var od by mutableStateOf(OdState())

    var routeLons: DoubleArray = DoubleArray(0)
    var routeLats: DoubleArray = DoubleArray(0)
    var routeCum: DoubleArray = DoubleArray(0)
    var routeVersion by mutableStateOf(0)
    var subscriptions by mutableStateOf<List<TrainSubscription>>(emptyList())
    var journeys by mutableStateOf<List<JourneySubscription>>(emptyList())
    var dataUpdating by mutableStateOf(false)
    var dataUpdateMessage by mutableStateOf("")
    var trainPanelExpanded by mutableStateOf(false)
    var profileName by mutableStateOf("乘客")
    var profileAvatar by mutableStateOf<ImageBitmap?>(null)
    var updateChecking by mutableStateOf(false)
    var updateDownloading by mutableStateOf(false)
    var updateChecked by mutableStateOf(false)
    var updateProgress by mutableStateOf(0f)
    var updateCurrentVersion by mutableStateOf("")
    var updateAvailable by mutableStateOf<AppUpdate.Info?>(null)
    var updateFile by mutableStateOf<File?>(null)
    var updateError by mutableStateOf<String?>(null)

    val frame = FrameData()
    var frameVersion by mutableStateOf(0)
    private var dirty = true
    private var flyJob: Job? = null
    private var pendingFitRoute: Train? = null

    init {
        val profileApp = getApplication<Application>()
        updateCurrentVersion = runCatching {
            profileApp.packageManager.getPackageInfo(profileApp.packageName, 0).versionName
        }.getOrNull() ?: "0"
        profileName = ProfileStore.loadName(profileApp)
        profileAvatar = decodeAvatar(ProfileStore.avatarFile(profileApp))
        subscriptions = SubscriptionStore.pruneExpired(getApplication<Application>(), System.currentTimeMillis())
        journeys = JourneyStore.pruneExpired(getApplication<Application>(), System.currentTimeMillis())
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val storedData = File(app.filesDir, "data")
                val open: (String) -> java.io.InputStream = { name ->
                    val f = File(storedData, name)
                    if (f.isFile) f.inputStream() else app.assets.open("data/$name")
                }
                val m = withContext(Dispatchers.IO) {
                    DataLoader.loadModel(open) { label ->
                        mainHandler.post { loadingText = label }
                    }
                }
                val b = withContext(Dispatchers.IO) { BasemapLoader.load(open) }
                ModelRepo.current = m
                model = m
                basemap = b
                homePlace = resolveHomePlace(m)
                loading = false
                tryInitialFit()
                startTicker()
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
                loading = false
            }
        }
    }

    private fun startTicker() {
        viewModelScope.launch {
            var lastTick = SystemClock.uptimeMillis()
            var lastCompute = 0L
            var lastUi = 0L
            while (isActive) {
                delay(30)
                val up = SystemClock.uptimeMillis()
                val dt = (up - lastTick).coerceAtMost(500L)
                lastTick = up
                val m = model ?: continue
                if (playing) {
                    currentT = if (live) System.currentTimeMillis() else currentT + (dt * speed)
                    val pb = playbackOf
                    if (pb != null && selectedTrain === pb) {
                        val rel = (currentT - dayStartMs(selectedDay)) / 60000.0
                        val leg = selectedLeg
                        val endK = leg?.get(1) ?: (pb.n - 1)
                        val endMin = if (leg != null) pb.arr[endK].toDouble() else pb.end
                        if (rel > endMin + 0.5) {
                            playing = false
                            playbackOf = null
                            toast("${pb.code} 已到达${if (leg == null) "终点 " else " "}${m.stations[pb.st[endK]].name}")
                            dirty = true
                        }
                    }
                    if (follow && mapActive) {
                        val t = selectedTrain
                        if (t != null) {
                            val rel = (currentT - dayStartMs(selectedDay)) / 60000.0
                            val st = m.state(t, rel)
                            if (st != null) {
                                flyJob?.cancel()
                                camera = focusCamera(st.lon, st.lat, camera.zoom)
                            }
                        }
                    }
                }
                // Trains move very slowly in real time; refreshing every 500 ms
                // keeps them visually smooth while reducing main-thread work a lot.
                val computeInterval = when {
                    live -> 2000L
                    speed <= 10 -> 1000L
                    speed < 60 -> 250L
                    else -> 100L
                }
                if (mapActive && playing && up - lastCompute >= computeInterval) {
                    compute(currentT)
                    lastCompute = up
                }
                if (dirty) {
                    if (mapActive) {
                        compute(currentT)
                        lastCompute = up
                    }
                    dirty = false
                }
                if (up - lastUi >= 500) {
                    timeMs = currentT
                    lastUi = up
                }
            }
        }
    }

    fun refreshSubscriptionService() {
        SubscriptionNotifier.refresh(getApplication<Application>())
    }

    fun addOrUpdateSubscription(sub: TrainSubscription) {
        subscriptions = SubscriptionStore.upsert(getApplication<Application>(), sub)
        SubscriptionNotifier.refresh(getApplication<Application>())
    }

    fun removeSubscription(id: String) {
        subscriptions = SubscriptionStore.remove(getApplication<Application>(), id)
        SubscriptionNotifier.refresh(getApplication<Application>())
    }

    fun subscriptionFor(t: Train, day: Int): TrainSubscription? =
        subscriptions.firstOrNull { it.ti == t.ti && it.day == day }

    fun subscribeJourney(o: TransferOption) {
        val m = model ?: return
        val j = JourneySubscription.fromTransfer(m, o) ?: return
        if (j.endMs <= System.currentTimeMillis()) {
            toast("该中转行程已结束")
            return
        }
        journeys = JourneyStore.upsert(getApplication<Application>(), j)
        SubscriptionNotifier.refresh(getApplication<Application>())
        toast(if (journeys.any { it.id == j.id }) "已订阅整个中转旅程" else "订阅失败")
    }

    fun journeyFor(o: TransferOption): JourneySubscription? {
        val m = model ?: return null
        val j = JourneySubscription.fromTransfer(m, o) ?: return null
        return journeys.firstOrNull { it.id == j.id }
    }

    fun removeJourney(id: String) {
        journeys = JourneyStore.remove(getApplication<Application>(), id)
        SubscriptionNotifier.refresh(getApplication<Application>())
    }

    /**
     * Fetch the latest public timetable snapshot. This is the only operation
     * that uses the network; it never runs automatically.
     */
    fun checkForDataUpdate() {
        if (dataUpdating || loading) return
        val app = getApplication<Application>()
        val current = model
        if (current == null) {
            toast("数据尚未加载")
            return
        }
        dataUpdating = true
        dataUpdateMessage = "正在检查最新数据…"
        viewModelScope.launch {
            try {
                val remote = withContext(Dispatchers.IO) { DataUpdater.fetchMeta() }
                val newerByDate = (remote.dates.lastOrNull() ?: "") > (current.meta.dates.lastOrNull() ?: "")
                if (!newerByDate && !DataUpdater.isNewer(remote.generatedAt, current.meta.generatedAt)) {
                    dataUpdateMessage = "已是最新数据（${current.meta.generatedAt.take(10)}）"
                    toast("已是最新数据")
                    return@launch
                }
                dataUpdateMessage = "发现新数据，准备下载…"
                val result = withContext(Dispatchers.IO) {
                    DataUpdater.downloadAndInstall(app) { message ->
                        mainHandler.post { dataUpdateMessage = message }
                    }
                }
                val dropped = applyUpdatedData(result)
                dataUpdateMessage = "数据已更新至 ${result.generatedAt.take(10)}"
                if (dropped > 0) {
                    toast("数据已更新，$dropped 个订阅因车次调整失效")
                } else {
                    toast("数据已更新")
                }
            } catch (e: Exception) {
                dataUpdateMessage = "更新失败：${e.message ?: e.javaClass.simpleName}"
                toast(dataUpdateMessage)
            } finally {
                dataUpdating = false
            }
        }
    }

    private fun decodeAvatar(file: File): ImageBitmap? {
        if (!file.isFile) return null
        return runCatching {
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeFile(file.absolutePath, options)?.asImageBitmap()
        }.getOrNull()
    }

    fun checkForAppUpdate() {
        if (updateChecking || updateDownloading) return
        updateChecking = true
        updateChecked = false
        updateError = null
        updateAvailable = null
        updateFile = null
        updateProgress = 0f
        viewModelScope.launch {
            val result = AppUpdate.check(updateCurrentVersion)
            updateChecking = false
            updateChecked = true
            result.onSuccess { updateAvailable = it }
                .onFailure { updateError = it.message ?: it.javaClass.simpleName }
        }
    }

    fun downloadAppUpdate() {
        val info = updateAvailable ?: return
        if (updateDownloading) return
        updateDownloading = true
        updateProgress = 0f
        updateError = null
        viewModelScope.launch {
            val app = getApplication<Application>()
            val result = AppUpdate.download(app, info) { done, total ->
                val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                mainHandler.post { updateProgress = fraction }
            }
            updateDownloading = false
            result.onSuccess {
                updateFile = it
                updateProgress = 1f
            }.onFailure { updateError = it.message ?: it.javaClass.simpleName }
        }
    }

    fun updateProfileName(name: String) {
        val clean = name.trim().ifEmpty { ProfileStore.DEFAULT_NAME }.take(24)
        profileName = clean
        ProfileStore.saveName(getApplication(), clean)
    }

    fun updateProfileAvatar(uri: Uri) {
        val app = getApplication<Application>()
        if (ProfileStore.saveAvatar(app, uri)) {
            profileAvatar = decodeAvatar(ProfileStore.avatarFile(app))
            toast(if (profileAvatar != null) "头像已更新" else "图片无法读取")
        } else {
            toast("头像更新失败")
        }
    }

    fun clearProfileAvatar() {
        val app = getApplication<Application>()
        ProfileStore.clearAvatar(app)
        profileAvatar = null
        toast("已恢复默认头像")
    }

    private fun applyUpdatedData(result: DataUpdater.UpdateResult): Int {
        val app = getApplication<Application>()
        val oldSubs = subscriptions
        val remapped = remapSubscriptions(result.model, oldSubs)
        val oldJourneys = journeys
        val remappedJourneys = oldJourneys.mapNotNull { remapJourney(result.model, it) }
        val now = System.currentTimeMillis()
        clearSelection()
        selectedStation = null
        selectedLeg = null
        selectedDay = 0
        od = OdState()
        model = result.model
        basemap = result.basemap
        homePlace = resolveHomePlace(result.model)
        subscriptions = remapped
        SubscriptionStore.save(app, remapped)
        subscriptions = SubscriptionStore.pruneExpired(app, now)
        journeys = remappedJourneys
        JourneyStore.save(app, remappedJourneys)
        journeys = JourneyStore.pruneExpired(app, now)
        SubscriptionNotifier.refresh(app)
        frame.n = 0
        frameVersion++
        dirty = true
        return oldSubs.size - subscriptions.size + oldJourneys.size - journeys.size
    }

    private fun remapSubscriptions(m: Model, old: List<TrainSubscription>): List<TrainSubscription> {
        if (old.isEmpty()) return emptyList()
        return old.mapNotNull { s ->
            val t = m.trainByCode[s.code]?.firstOrNull { it.ti == s.ti }
                ?: m.trainByCode[s.code]?.firstOrNull()
                ?: return@mapNotNull null
            val sk = t.st.indices.firstOrNull { m.stations[t.st[it]].name == s.startStation } ?: return@mapNotNull null
            val ek = t.st.indices.firstOrNull { it > sk && m.stations[t.st[it]].name == s.endStation } ?: return@mapNotNull null
            val base = dayStartMs(s.day)
            s.copy(
                id = "${t.ti}-${s.day}",
                ti = t.ti,
                cls = t.cls,
                startK = sk,
                endK = ek,
                totalStops = t.n,
                origin = m.stations[t.st[0]].name,
                destination = m.stations[t.st[t.n - 1]].name,
                startMs = base + t.dep[sk] * 60000L,
                endMs = base + t.arr[ek] * 60000L,
            )
        }
    }

    private fun remapJourney(m: Model, j: JourneySubscription): JourneySubscription? {
        if (j.legs.isEmpty()) return null
        val legs = remapSubscriptions(m, j.legs)
        if (legs.size != j.legs.size) return null
        val transfer = if (legs.size > 1) {
            val x = legs[0].endStation
            val y = legs[1].startStation
            if (x == y) x else "$x → $y"
        } else j.transferStation
        return j.copy(
            title = "${legs.first().startStation} → ${legs.last().endStation}",
            startStation = legs.first().startStation,
            endStation = legs.last().endStation,
            startMs = legs.first().startMs,
            endMs = legs.last().endMs,
            transferStation = transfer,
            legs = legs,
        )
    }

    private fun compute(ms: Long) {
        val m = model ?: return
        val f = frame
        f.n = 0
        f.counts.fill(0)
        val fl = filters
        m.forEachActiveRun(ms, fl) { t, day, rel ->
            val st = m.state(t, rel) ?: return@forEachActiveRun
            f.ensure(1)
            val i = f.n
            f.trains[i] = t
            f.days[i] = day
            f.rels[i] = rel
            f.lons[i] = st.lon
            f.lats[i] = st.lat
            f.bearings[i] = st.bearing
            f.stateI[i] = st.i
            f.stateJ[i] = st.j
            f.moving[i] = st.moving
            f.speeds[i] = st.speed
            f.dists[i] = st.d
            f.counts[Model.classIndex(t.cls)]++
            f.n++
        }
        frameVersion++
    }

    // ---------------- camera ----------------
    fun onViewport(w: Int, h: Int) {
        if (w == viewportW && h == viewportH) return
        viewportW = w
        viewportH = h
        tryInitialFit()
        val pending = pendingFitRoute
        if (pending != null && w > 0 && h > 0) {
            pendingFitRoute = null
            fitRoute(pending)
        }
    }

    private fun tryInitialFit() {
        if (initialFitDone || model == null || viewportW <= 0 || viewportH <= 0) return
        initialFitDone = true
        // A selection made from the home / OD tab already requested a camera move
        // (train position, station or route). Do not overwrite it with the
        // country-wide default view when the map tab is opened for the first time.
        if (selectedTrain != null || selectedStation != null) {
            flyJob?.cancel()
            val train = selectedTrain
            if (train != null) {
                val rel = (currentT - dayStartMs(selectedDay)) / 60000.0
                val state = model?.state(train, rel)
                if (state != null) camera = focusCamera(state.lon, state.lat, max(camera.zoom, 7.0))
            } else {
                val station = selectedStation?.let { model?.stations?.getOrNull(it) }
                if (station?.lon != null && station.lat != null) {
                    camera = focusCamera(station.lon, station.lat, max(camera.zoom, 9.0))
                }
            }
            return
        }
        val w = viewportW
        val h = viewportH
        val compact = w < 720 * density
        val cam = Projection.fitBounds(
            73.5, 17.8, 135.0, 53.6, w, h,
            padLeft = if (compact) 8 * density else 50 * density,
            padTop = if (compact) 142 * density else 100 * density,
            padRight = if (compact) 8 * density else 270 * density,
            padBottom = if (compact) 170 * density else 140 * density,
            maxZoom = 8.0,
        )
        if (cam != null) camera = cam
    }

    fun onMapGesture(centroid: Offset, pan: Offset, zoom: Float, w: Int, h: Int) {
        flyJob?.cancel()
        if (pan != Offset.Zero || zoom != 1f) follow = false
        camera = Projection.applyGesture(
            camera = camera,
            w = w,
            h = h,
            centroidX = centroid.x.toDouble(),
            centroidY = centroid.y.toDouble(),
            panX = pan.x.toDouble(),
            panY = pan.y.toDouble(),
            zoomFactor = zoom.toDouble(),
        )
    }

    /**
     * Point the camera at a lon/lat. On phones the detail sheet occupies the
     * lower part of the map, so the chosen train/station is placed in the upper
     * half of the visible map instead of dead centre.
     */
    private fun focusCamera(lon: Double, lat: Double, zoom: Double): MapCamera {
        if (viewportW <= 0 || viewportH <= 0) return MapCamera(lon, lat, zoom)
        val ws = Projection.worldSize(zoom)
        val targetY = if (compact()) viewportH * 0.25 else viewportH / 2.0
        val cy = Projection.mercY(lat) - (targetY - viewportH / 2.0) / ws
        return MapCamera(lon, Projection.latOf(cy), zoom)
    }

    fun flyTo(lon: Double, lat: Double, zoom: Double, durationMs: Long = 450) {
        val z = zoom.coerceIn(Projection.MIN_ZOOM, Projection.MAX_ZOOM)
        val target = if (selectedTrain != null || selectedStation != null) focusCamera(lon, lat, z) else MapCamera(lon, lat, z)
        animateCamera(target, durationMs)
    }

    private fun animateCamera(target: MapCamera, durationMs: Long) {
        flyJob?.cancel()
        val from = camera
        if (from.lon == target.lon && from.lat == target.lat && from.zoom == target.zoom) return
        flyJob = viewModelScope.launch {
            val start = SystemClock.uptimeMillis()
            while (isActive) {
                val t = ((SystemClock.uptimeMillis() - start) / durationMs.toDouble()).coerceIn(0.0, 1.0)
                val e = t * t * (3 - 2 * t)
                camera = MapCamera(
                    from.lon + (target.lon - from.lon) * e,
                    from.lat + (target.lat - from.lat) * e,
                    from.zoom + (target.zoom - from.zoom) * e,
                )
                if (t >= 1.0) break
                delay(16)
            }
        }
    }

    private fun compact(): Boolean = viewportW < 720 * density

    fun fitRoute(t: Train, centered: Boolean = false) {
        val lons = routeLons
        val lats = routeLats
        if (lons.size < 2) return
        var minLon = lons[0]
        var maxLon = lons[0]
        var minLat = lats[0]
        var maxLat = lats[0]
        for (i in lons.indices) {
            if (lons[i] < minLon) minLon = lons[i]
            if (lons[i] > maxLon) maxLon = lons[i]
            if (lats[i] < minLat) minLat = lats[i]
            if (lats[i] > maxLat) maxLat = lats[i]
        }
        val w = viewportW
        val h = viewportH
        if (w <= 0 || h <= 0) return
        val cs = compact()
        val cam = Projection.fitBounds(
            minLon, minLat, maxLon, maxLat, w, h,
            padLeft = when {
                centered -> 26 * density
                cs -> 16 * density
                else -> 420 * density
            },
            padTop = when {
                centered -> 26 * density
                cs -> 150 * density
                else -> 80 * density
            },
            padRight = when {
                centered -> 26 * density
                cs -> 16 * density
                else -> 280 * density
            },
            padBottom = when {
                centered -> 26 * density
                cs -> min(380 * density, h * 0.5f)
                else -> 160 * density
            },
            maxZoom = 10.0,
        )
        if (cam != null) animateCamera(cam, 600)
    }

    /** Center the camera on the selected train, or on its origin/terminal before/after the run. */
    fun focusSelectedTrain() {
        val m = model ?: return
        val t = selectedTrain ?: return
        val rel = (timeMs - dayStartMs(selectedDay)) / 60000.0
        val st = m.state(t, rel)
        val station = when {
            st != null -> null
            rel > t.end -> m.stations[t.st[t.n - 1]]
            else -> m.stations[t.st[0]]
        }
        if (st != null) {
            camera = focusCamera(st.lon, st.lat, max(camera.zoom, 7.0))
            dirty = true
        } else if (station?.lon != null && station.lat != null) {
            animateCamera(focusCamera(station.lon, station.lat, max(camera.zoom, 7.0)), 500)
        }
    }

    fun onMapTap(x: Float, y: Float, w: Int, h: Int, thresholdPx: Float) {
        val m = model ?: return
        val f = frame
        var bestTrain = -1
        var bestTrainD = thresholdPx * thresholdPx * 1.4f
        for (i in 0 until f.n) {
            val p = Projection.project(camera, w, h, f.lons[i], f.lats[i])
            val dx = (p[0] - x).toFloat()
            val dy = (p[1] - y).toFloat()
            val d2 = dx * dx + dy * dy
            if (d2 < bestTrainD) {
                bestTrainD = d2
                bestTrain = i
            }
        }
        if (bestTrain >= 0) {
            val t = f.trains[bestTrain] ?: return
            selectTrain(t, f.days[bestTrain], null, fly = true)
            return
        }
        var bestStation = -1
        var bestStationD = thresholdPx * thresholdPx
        for (s in m.stations) {
            if (s.lon == null || s.lat == null || s.flag == 0) continue
            val tier = m.stationTiers[s.i]
            val minDot = when (tier) {
                1 -> 4.2
                2 -> 5.8
                3 -> 7.3
                4 -> 8.8
                else -> 99.0
            }
            if (camera.zoom < minDot) continue
            val p = Projection.project(camera, w, h, s.lon, s.lat)
            val dx = (p[0] - x).toFloat()
            val dy = (p[1] - y).toFloat()
            val d2 = dx * dx + dy * dy
            if (d2 < bestStationD) {
                bestStationD = d2
                bestStation = s.i
            }
        }
        if (bestStation >= 0) selectStation(bestStation, fly = true)
    }

    // ---------------- time ----------------
    fun setTime(ms: Long, keepPlaying: Boolean = true) {
        live = false
        currentT = ms
        timeMs = ms
        if (!keepPlaying) playing = false
        dirty = true
    }

    fun goLive() {
        val now = System.currentTimeMillis()
        live = true
        playing = true
        speed = 1
        currentT = now
        timeMs = now
        playbackOf = null
        dirty = true
        val today = cst(now).dayNum
        selectedDay = today
        if (od.open && od.day != null && od.day != today) {
            setOdDay(today)
        }
    }

    fun changeSpeed(s: Int) {
        speed = s
        if (s != 1) live = false
        playing = true
        dirty = true
    }

    fun togglePlay() {
        playing = !playing
        if (playing && live) currentT = System.currentTimeMillis()
        if (!playing) live = false
        dirty = true
    }

    fun stepTime(deltaMs: Long) = setTime(currentT + deltaMs)

    /** Move the timeline by whole days, clamped to the bundled snapshot range. */
    fun stepDay(delta: Int) {
        val m = model ?: return
        if (m.dates.isEmpty()) return
        val minDay = m.dates.minOf { dayNumOf(it) }
        val maxDay = m.dates.maxOf { dayNumOf(it) }
        val current = cst(currentT)
        val target = (current.dayNum + delta).coerceIn(minDay, maxDay)
        setTime(dayStartMs(target) + (current.minutes * 60000.0).toLong())
    }

    private fun resolveHomePlace(m: Model): Place? {
        val key = prefs.getString("homePlaceKey", "") ?: ""
        if (key.isEmpty()) return null
        return when {
            key.startsWith("C:") -> {
                val name = key.substring(2)
                if ((m.cityStations[name]?.size ?: 0) > 0) m.cityPlace(name) else null
            }
            key.startsWith("S:") -> {
                val name = key.substring(2)
                m.stationByName[name]?.let { m.stationPlace(it.i) }
            }
            else -> null
        }
    }

    fun updateHomePlace(p: Place?) {
        homePlace = p
        prefs.edit().putString("homePlaceKey", p?.key ?: "").apply()
    }

    fun openHomePlaceOnMap() {
        val p = homePlace ?: return
        val m = model ?: return
        val i = if (p.type == "city") m.cityStations[p.name]?.firstOrNull() else p.set.firstOrNull()
        if (i != null) selectStation(i)
    }

    fun updateMapActive(active: Boolean) {
        if (mapActive == active) return
        mapActive = active
        if (active) dirty = true
    }

    fun hideOdOverlay() {
        if (od.open) od = od.copy(open = false)
    }

    fun clearSelection() {
        pendingFitRoute = null
        selectedTrain = null
        selectedStation = null
        trainPanelExpanded = false
        follow = false
        playbackOf = null
        od = od.copy(open = false)
        routeLons = DoubleArray(0)
        routeLats = DoubleArray(0)
        routeCum = DoubleArray(0)
        routeVersion++
        dirty = true
    }

    // ---------------- selection ----------------
    fun selectTrain(t: Train, day: Int? = null, leg: IntArray? = null, fly: Boolean = true) {
        val m = model ?: return
        val d = day ?: m.pickRunDay(t, currentT)
        selectedTrain = t
        selectedDay = d
        selectedLeg = leg
        selectedStation = null
        follow = false
        playbackOf = null
        od = od.copy(open = false)
        val (lons, lats) = m.routeCoords(t)
        routeLons = lons
        routeLats = lats
        val cum = DoubleArray(lons.size)
        for (i in 1 until lons.size) {
            cum[i] = cum[i - 1] + haversine(lons[i - 1], lats[i - 1], lons[i], lats[i])
        }
        routeCum = cum
        routeVersion++
        pendingFitRoute = null
        if (fly && t.drawable) {
            val rel = (currentT - dayStartMs(d)) / 60000.0
            val st = m.state(t, rel)
            if (st != null) {
                flyTo(st.lon, st.lat, max(camera.zoom, 7.0))
            } else if (viewportW > 0 && viewportH > 0) {
                fitRoute(t)
            } else {
                pendingFitRoute = t
            }
        }
        dirty = true
    }

    fun selectStation(i: Int, fly: Boolean = true) {
        val m = model ?: return
        pendingFitRoute = null
        val s = m.stations[i]
        selectedStation = i
        selectedTrain = null
        selectedLeg = null
        follow = false
        playbackOf = null
        od = od.copy(open = false)
        routeLons = DoubleArray(0)
        routeLats = DoubleArray(0)
        routeCum = DoubleArray(0)
        routeVersion++
        if (fly && s.lon != null && s.lat != null) {
            flyTo(s.lon, s.lat, max(camera.zoom, 9.0))
        }
        dirty = true
    }

    fun cycleDay() {
        val m = model ?: return
        val t = selectedTrain ?: return
        val day = selectedDay
        val cands = (-3..10).filter { it != 0 && m.runsOnDay(t, day + it) }.map { day + it }
        val next = cands.firstOrNull { it > day } ?: cands.firstOrNull()
        if (next == null) {
            toast("没有其他开行日期")
            return
        }
        selectedDay = next
        dirty = true
        toast("已切换到 ${dev.dariondong.railtrail.util.dateOfDayNum(next)} 始发的 ${t.code}")
    }

    fun startPlayback() {
        val t = selectedTrain ?: return
        val m = model ?: return
        if (!t.drawable) {
            toast("该车次无法在地图上显示")
            return
        }
        val leg = selectedLeg
        playbackOf = t
        follow = true
        val start = if (leg != null) max(t.t0, t.dep[leg[0]].toDouble()) else t.t0
        setTime(dayStartMs(selectedDay) + ((start - 1) * 60000.0).toLong())
        speed = playbackSpeed
        playing = true
        live = false
        dirty = true
        val st = m.state(t, start)
        if (st != null) flyTo(st.lon, st.lat, max(camera.zoom, 8.0))
        toast("回放 ${t.code}：${playbackSpeed} 倍速")
    }

    fun toggleFollow() {
        follow = !follow
        dirty = true
    }

    fun changePlaybackSpeed(s: Int) {
        playbackSpeed = s
        if (playbackOf != null) changeSpeed(s)
    }

    fun stopFollowAndFit(t: Train) {
        follow = false
        fitRoute(t)
        dirty = true
    }

    // ---------------- theme / filters ----------------
    fun updateFontScale(scale: Float) {
        val value = scale.coerceIn(0.85f, 1.35f)
        fontScale = value
        prefs.edit().putFloat("fontScale", value).apply()
    }

    fun toggleTheme() {
        theme = if (theme == RpTheme.DARK) RpTheme.LIGHT else RpTheme.DARK
        prefs.edit().putString("theme", if (theme == RpTheme.LIGHT) "light" else "dark").apply()
        frameVersion++
    }

    fun toggleTraffic() {
        traffic = !traffic
        frameVersion++
    }

    fun toggleLabels() {
        labels = !labels
        prefs.edit().putBoolean("labels", labels).apply()
        frameVersion++
    }

    fun toggleFilter(c: Char) {
        val idx = Model.classIndex(c)
        val copy = filters.copyOf()
        copy[idx] = !copy[idx]
        filters = copy
        dirty = true
    }

    fun soloFilter(c: Char) {
        val copy = BooleanArray(Model.CLASS_ORDER.size) { false }
        copy[Model.classIndex(c)] = true
        filters = copy
        dirty = true
    }

    // ---------------- search ----------------
    fun searchAll(q: String): List<SearchItem> {
        val m = model ?: return emptyList()
        val out = ArrayList<SearchItem>()
        val Q = q.uppercase()
        val today = cst(currentT).dayNum
        val odm = Regex("^(.+?)\\s*(?:到|至|→|->|—|－|-|>|\\s)\\s*(.+)$").find(q)
        if (odm != null) {
            val a = m.resolvePlaceExact(odm.groupValues[1])
            val b = m.resolvePlaceExact(odm.groupValues[2])
            if (a != null && b != null && a.key != b.key) out.add(SearchItem.SearchOd(a, b))
        }
        if (Regex("^[A-Z]?\\d{0,5}$").matches(Q) && Q.isNotEmpty()) {
            val hits = ArrayList<String>()
            for (c in m.searchCodes) {
                if (c == Q) hits.add(0, c) else if (c.startsWith(Q)) hits.add(c)
                if (hits.size >= 40) break
            }
            for (c in hits.take(8)) {
                for (t in m.trainByCode[c]!!.take(2)) {
                    out.add(SearchItem.SearchTrain(t, m.runsOnDay(t, today)))
                }
            }
        }
        for ((s, _) in m.stationMatches(q).take(6)) out.add(SearchItem.SearchStation(s))
        return out
    }

    // ---------------- OD ----------------
    private fun odPlace(which: Int, p: Place) {
        val cur = od
        od = if (which == 0) cur.copy(from = p) else cur.copy(to = p)
        if (od.from != null && od.to != null) runOd()
    }

    fun openOdPanel() {
        selectedTrain = null
        selectedStation = null
        selectedLeg = null
        follow = false
        playbackOf = null
        routeLons = DoubleArray(0)
        routeLats = DoubleArray(0)
        routeCum = DoubleArray(0)
        routeVersion++
        od = od.copy(open = true, day = od.day ?: cst(currentT).dayNum)
        dirty = true
    }

    fun setOdPlace(which: Int, p: Place) = odPlace(which, p)

    fun odStartFromStation(i: Int) {
        val m = model ?: return
        openOdPanel()
        od = od.copy(from = m.stationPlace(i))
        if (od.to != null) runOd()
    }

    fun odEndAtStation(i: Int) {
        val m = model ?: return
        openOdPanel()
        od = od.copy(to = m.stationPlace(i))
        if (od.from != null) runOd()
    }

    fun swapOd() {
        val cur = od
        od = cur.copy(from = cur.to, to = cur.from)
        if (od.from != null && od.to != null) runOd()
    }

    fun setOdDay(day: Int) {
        od = od.copy(day = day)
        if (od.from != null && od.to != null) runOd()
    }

    fun setOdFilter(f: String) {
        od = od.copy(filter = f)
    }

    fun setOdSort(s: String) {
        od = od.copy(sort = s)
    }

    fun setOdXferSort(s: String) {
        od = od.copy(xferSort = s)
    }

    fun setOdXferSame(v: Boolean) {
        od = od.copy(xferSameStation = v)
    }

    fun toggleTrainPanelExpanded() {
        trainPanelExpanded = !trainPanelExpanded
    }

    fun setOdResultTab(tab: String) {
        val next = od.copy(resultTab = tab)
        od = next
        if (tab == "transfer" && !next.xferShown) showTransfers()
    }

    fun runOd() {
        val m = model ?: return
        val cur = od
        val from = cur.from
        val to = cur.to
        val day = cur.day ?: cst(currentT).dayNum
        if (from == null || to == null) {
            toast(if (from == null) "请填写出发站" else "请填写到达站")
            return
        }
        if (from.key == to.key) {
            toast("出发地和目的地不能相同")
            return
        }
        od = cur.copy(
            day = day, loading = true, direct = null, xfer = null,
            xferShown = false, transferring = false,
            xferSort = "dep", xferSameStation = false, resultTab = "direct",
        )
        viewModelScope.launch {
            val (direct, xfer) = withContext(Dispatchers.Default) {
                val d = m.queryDirect(from.set, to.set, day)
                val x = if (d.size < 3) m.transferOptions(from.set, to.set, day) else null
                d to x
            }
            val now = od
            if (now.from?.key == from.key && now.to?.key == to.key && now.day == day) {
                od = now.copy(direct = direct, xfer = xfer, xferShown = xfer != null, loading = false)
            }
        }
    }

    fun showTransfers() {
        val m = model ?: return
        val cur = od
        val from = cur.from ?: return
        val to = cur.to ?: return
        val day = cur.day ?: cst(currentT).dayNum
        if (cur.xfer != null) {
            od = cur.copy(day = day, xferShown = true)
            return
        }
        od = cur.copy(day = day, transferring = true, xferShown = true)
        viewModelScope.launch {
            val x = withContext(Dispatchers.Default) { m.transferOptions(from.set, to.set, day) }
            val now = od
            if (now.from?.key == from.key && now.to?.key == to.key && now.day == day) {
                od = now.copy(xfer = x, transferring = false, xferShown = true)
            }
        }
    }

    fun pickOdLeg(leg: Leg) {
        val m = model ?: return
        selectTrain(leg.t, leg.day, intArrayOf(leg.ka, leg.kb), fly = false)
        setTime(leg.dep - 60000L)
        val s = m.stations[leg.t.st[leg.ka]]
        if (s.lon != null && s.lat != null) flyTo(s.lon, s.lat, max(camera.zoom, 8.0))
        toast("时间已调到 ${leg.t.code} 在${s.name}发车前 1 分钟")
    }

    fun toast(msg: String) {
        val app = getApplication<Application>()
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
        } else {
            mainHandler.post { Toast.makeText(app, msg, Toast.LENGTH_SHORT).show() }
        }
    }
}

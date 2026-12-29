package dev.dariondong.railtrail.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.dariondong.railtrail.data.BoardRow
import dev.dariondong.railtrail.data.Model
import dev.dariondong.railtrail.data.TrainSubscription
import dev.dariondong.railtrail.data.Train
import dev.dariondong.railtrail.util.cst
import dev.dariondong.railtrail.util.dayStartMs
import dev.dariondong.railtrail.util.dateOfDayNum
import dev.dariondong.railtrail.util.fmtClock
import dev.dariondong.railtrail.util.fmtDur
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt
import java.text.NumberFormat

private const val HOME_WINDOW_MS = 24 * 60 * 60 * 1000L

@Composable
private fun rememberNow(intervalMs: Long = 1_000L): Long {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(intervalMs)
        }
    }
    return now
}

private fun greetingOf(ms: Long): String {
    val hour = cst(ms).minutes / 60.0
    return when {
        hour < 5 -> "夜深了"
        hour < 11 -> "早上好"
        hour < 13 -> "中午好"
        hour < 18 -> "下午好"
        else -> "晚上好"
    }
}

private fun dayLabel(ms: Long, today: Int): String {
    val d = cst(ms).dayNum
    return when (d - today) {
        0 -> "今天"
        1 -> "明天"
        2 -> "后天"
        else -> dateOfDayNum(d).substring(5).replace('-', '/')
    }
}

private fun countdownClock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format("%02d:%02d:%02d", h, m, sec) else String.format("%02d:%02d", m, sec)
}

private fun relativeText(ms: Long): String {
    if (ms <= 0) return "即将发车"
    val sec = ms / 1000
    return when {
        sec < 60 -> "不到 1 分钟"
        sec < 3600 -> "${sec / 60} 分钟后"
        else -> {
            val h = sec / 3600
            val m = (sec % 3600) / 60
            if (m > 0) "${h} 小时 ${m} 分后" else "${h} 小时后"
        }
    }
}

private fun nf(n: Int): String = NumberFormat.getIntegerInstance().format(n)

private fun BoardRow.eventTime(): Long = if (k == 0) dep else arr

private fun BoardRow.isDwelling(now: Long): Boolean =
    k != t.n - 1 && dep > arr && arr <= now && now < dep

private fun sameStationStop(a: BoardRow, b: BoardRow): Boolean =
    a.t === b.t && a.day == b.day && a.station == b.station && a.k == b.k

private fun Train.stopSummary(): String {
    val via = n - 2
    return if (via <= 0) "直达" else "经停 $via 站"
}

private fun Train.kmSummary(): String? {
    if (anchors.size < 2) return null
    val metres = dist[anchors[anchors.size - 1]] - dist[anchors[0]]
    if (metres <= 0) return null
    return "里程 ${(metres / 1000).roundToInt()} km"
}

private fun Train.dailySummary(m: Model): String? =
    if (days.count { it } < m.dates.size) "非每日开行" else null

private fun Train.codesSummary(): String? =
    if (codes.contains('/')) "车次 $codes" else null

private fun Train.startSummary(): String =
    "始发 ${fmtClock(dep[0].toDouble())}${plusDayMark(dep[0])}"

private fun Train.endSummary(): String =
    "终到 ${fmtClock(arr[n - 1].toDouble())}${plusDayMark(arr[n - 1])}"

private fun trainMetaLine(t: Train, m: Model): String = listOfNotNull(
    TRAIN_CLASS_NAMES[t.cls] ?: "旅客列车",
    "全程 ${fmtDur(t.end - t.start)}",
    t.stopSummary(),
    t.kmSummary(),
    t.startSummary(),
    t.endSummary(),
    t.dailySummary(m),
    t.codesSummary(),
).joinToString(" · ")

private fun trainShortMeta(t: Train, m: Model): String = listOfNotNull(
    TRAIN_CLASS_NAMES[t.cls] ?: "旅客列车",
    "全程 ${fmtDur(t.end - t.start)}",
    t.stopSummary(),
    t.endSummary(),
    t.dailySummary(m),
    t.codesSummary(),
).joinToString(" · ")

@Composable
fun HomeTab(
    vm: RailwayViewModel,
    ui: UiColors,
    query: String,
    onQueryChange: (String) -> Unit,
    searchOpen: Boolean,
    onSearchOpenChange: (Boolean) -> Unit,
    onPickSearch: (SearchItem) -> Unit,
    onOpenMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val m = vm.model ?: return
    val now = rememberNow()
    val c = cst(now)
    val theme = vm.theme
    val homePlace = vm.homePlace
    val results = if (query.isNotBlank()) vm.searchAll(query) else emptyList()
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    var picker by remember { mutableStateOf(false) }
    val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(context, "通知权限未开启，实时通知不会显示", Toast.LENGTH_SHORT).show()
        }
        vm.refreshSubscriptionService()
    }
    val enableNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
    LaunchedEffect(notificationsEnabled) {
        if (notificationsEnabled) vm.refreshSubscriptionService()
    }

    val allRows = remember(m, homePlace, c.dayNum) {
        if (homePlace == null) emptyList()
        else {
            val indices = homePlace.set
            if (indices.isEmpty()) emptyList()
            else listOf(c.dayNum, c.dayNum + 1).flatMap { d -> computeBoardRows(m, indices, d) }
        }
    }
    // Trains that are already standing at the chosen station/city and have not
    // departed yet. The soonest one is the hero; the rest stay in "接下来".
    val dwelling = allRows.filter { it.isDwelling(now) }.sortedBy { it.dep }
    // When nothing is standing there, show the next train due to arrive.
    val nextArrival = if (dwelling.isEmpty()) {
        allRows.filter { it.eventTime() >= now && it.eventTime() <= now + HOME_WINDOW_MS }
            .minByOrNull { it.eventTime() }
    } else null
    val heroRow = dwelling.firstOrNull() ?: nextArrival
    val upcomingDepartures = allRows
        .filter { it.k != it.t.n - 1 && it.dep >= now && it.dep <= now + HOME_WINDOW_MS }
        .sortedBy { it.dep }
    val upcoming = upcomingDepartures
        .filterNot { r ->
            dwelling.any { sameStationStop(it, r) } ||
                (nextArrival != null && sameStationStop(nextArrival, r))
        }
        .take(8)
    val activeSubscriptions = vm.subscriptions.filter { it.endMs > now }.sortedBy { it.startMs }

    val (inServiceCounts, inServiceTotal) = remember(m, now / 60000) {
        val arr = IntArray(10)
        var total = 0
        m.forEachActiveRun(now, null) { t, _, _ ->
            arr[Model.classIndex(t.cls)]++
            total++
        }
        arr to total
    }

    LazyColumn(
        modifier = modifier.statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppLogo(44.dp, ui)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(greetingOf(now), color = ui.muted, fontSize = 12.sp)
                    Text("轨途", color = ui.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }

        item(key = "search") {
            SearchBox(
                vm = vm,
                ui = ui,
                query = query,
                onQueryChange = onQueryChange,
                onSearch = { results.firstOrNull()?.let(onPickSearch) },
                onFocus = { if (query.isNotBlank()) onSearchOpenChange(true) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (searchOpen && query.isNotBlank()) {
            item(key = "search-results") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ui.cardSolid,
                    border = BorderStroke(1.dp, ui.border),
                    shadowElevation = 6.dp,
                    modifier = Modifier.animateItem(),
                ) {
                    SearchResultsPanel(
                        vm = vm,
                        ui = ui,
                        results = results,
                        onPick = {
                            focusManager.clearFocus()
                            onPickSearch(it)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (activeSubscriptions.isNotEmpty()) {
            item(key = "subscriptions-title") {
                SectionHeader(title = "我的订阅", trailing = "", ui = ui, onTrailing = {})
            }
            if (!notificationsEnabled) {
                item(key = "subscriptions-notification-banner") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ui.active,
                        border = BorderStroke(1.dp, ui.accent.copy(alpha = 0.22f)),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "实时通知未开启",
                                color = ui.text,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "开启",
                                color = ui.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { enableNotifications() }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
            items(activeSubscriptions, key = { "sub-${it.id}" }) { sub ->
                val train = findSubscriptionTrain(m, sub)
                SubscriptionCard(
                    ui = ui,
                    theme = theme,
                    sub = sub,
                    train = train,
                    model = m,
                    now = now,
                    modifier = Modifier.animateItem(),
                    onOpen = {
                        if (train != null) {
                            vm.setTime(now)
                            vm.selectTrain(
                                t = train,
                                day = sub.day,
                                leg = if (sub.isFull) null else intArrayOf(sub.startK, sub.endK),
                                fly = true,
                            )
                            onOpenMap()
                        }
                    },
                    onRemove = { vm.removeSubscription(sub.id) },
                )
            }
        }

        item(key = "chips") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .clickable { picker = true }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("常用车站", color = ui.muted, fontSize = 11.sp)
                    Spacer(Modifier.width(5.dp))
                    Text(homePlace?.text ?: "未设置", color = ui.text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text("  ›", color = ui.muted, fontSize = 12.sp)
                }
            }
        }

        if (homePlace == null || dwelling.isEmpty()) {
            item(key = "hero") {
                AnimatedContent(
                    targetState = homePlace,
                    transitionSpec = {
                        fadeIn(tween(240, easing = FastOutSlowInEasing))
                            .togetherWith(fadeOut(tween(160, easing = FastOutSlowInEasing)))
                    },
                    label = "home-hero-slot",
                ) { place ->
                    if (place == null) {
                        SetupStationCard(
                            ui = ui,
                            onPick = { picker = true },
                            onPopular = { name ->
                                if (m.cityStations[name] != null) vm.updateHomePlace(m.cityPlace(name))
                            },
                        )
                    } else {
                        StationHeroSection(
                            vm = vm,
                            ui = ui,
                            theme = theme,
                            hero = heroRow,
                            dwellingCount = 0,
                            now = now,
                            today = c.dayNum,
                            onOpenDwelling = { r ->
                                vm.setTime(now)
                                vm.selectTrain(r.t, r.day, fly = false)
                                val st = m.stations[r.station]
                                if (st.lon != null && st.lat != null) vm.flyTo(st.lon, st.lat, max(vm.camera.zoom, 8.0))
                                onOpenMap()
                            },
                            onOpenArrival = { r ->
                                vm.setTime(r.eventTime() - 60000L)
                                vm.selectTrain(r.t, r.day, fly = false)
                                val st = m.stations[r.station]
                                if (st.lon != null && st.lat != null) vm.flyTo(st.lon, st.lat, max(vm.camera.zoom, 8.0))
                                onOpenMap()
                            },
                        )
                    }
                }
            }
        }

        if (dwelling.isNotEmpty()) {
            item(key = "dwell-title") {
                SectionHeader(
                    title = "当前停靠",
                    trailing = "${dwelling.size} 列",
                    ui = ui,
                    onTrailing = {},
                )
            }
            items(dwelling, key = { "stop-${it.t.code}-${it.day}-${it.k}-${it.station}" }) { r ->
                TrainHero(
                    vm = vm,
                    ui = ui,
                    theme = theme,
                    row = r,
                    now = now,
                    today = c.dayNum,
                    dwelling = true,
                    label = "当前停靠",
                    chip = "停靠中",
                ) {
                    vm.setTime(now)
                    vm.selectTrain(r.t, r.day, fly = false)
                    val st = m.stations[r.station]
                    if (st.lon != null && st.lat != null) vm.flyTo(st.lon, st.lat, max(vm.camera.zoom, 8.0))
                    onOpenMap()
                }
            }
        }

        item(key = "next-title") {
            SectionHeader(
                title = "接下来",
                trailing = if (homePlace == null) "" else "查看车站",
                ui = ui,
                onTrailing = {
                    vm.openHomePlaceOnMap()
                    onOpenMap()
                },
            )
        }

        if (upcoming.isEmpty()) {
            item(key = "next-empty") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ui.cardSolid,
                    border = BorderStroke(1.dp, ui.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = when {
                            homePlace == null -> "设置常用车站后，这里显示接下来从那里出发的车次。"
                            dwelling.isEmpty() && nextArrival == null -> "未来 24 小时，这里没有到站或发车车次。"
                            else -> "未来 24 小时，没有更多从常用车站出发的车次。"
                        },
                        color = ui.muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        } else {
            items(upcoming, key = { "${it.t.code}-${it.day}-${it.k}-${it.station}" }) { r ->
                UpcomingTrainRow(
                    vm = vm,
                    ui = ui,
                    theme = theme,
                    row = r,
                    now = now,
                    today = c.dayNum,
                    modifier = Modifier.animateItem(),
                ) {
                    vm.setTime(r.dep - 60000L)
                    vm.selectTrain(r.t, r.day, fly = false)
                    val st = m.stations[r.station]
                    if (st.lon != null && st.lat != null) vm.flyTo(st.lon, st.lat, max(vm.camera.zoom, 8.0))
                    onOpenMap()
                }
            }
        }

        item(key = "live-title") {
            SectionHeader(title = "实时", trailing = "打开全景", ui = ui, onTrailing = onOpenMap)
        }

        item(key = "live-card") {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ui.cardSolid,
                border = BorderStroke(1.dp, ui.border),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(nf(inServiceTotal), color = ui.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(5.dp))
                        Text("列在途", color = ui.muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 3.dp))
                        Spacer(Modifier.weight(1f))
                        Text("此刻 · 北京时间", color = ui.faint, fontSize = 10.sp, modifier = Modifier.padding(bottom = 3.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        val classes = Model.CLASS_ORDER.filter { inServiceCounts[Model.classIndex(it)] > 0 }.toList()
                        for (row in classes.chunked(2)) {
                            Row(Modifier.fillMaxWidth()) {
                                for (cls in row) {
                                    Row(
                                        Modifier.weight(1f).padding(vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(Modifier.size(9.dp).clip(CircleShape).background(Color(trainColor(cls, theme))))
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            if (cls == 'O') "普客" else "$cls ${TRAIN_CLASS_SHORT[cls] ?: ""}",
                                            color = ui.text,
                                            fontSize = 11.sp,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(nf(inServiceCounts[Model.classIndex(cls)]), color = ui.muted, fontSize = 10.sp)
                                    }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "位置按图定时刻表推算；打开全景可拖动时间轴查看任意时刻，或搜索车次回放运行过程。",
                        color = ui.faint,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                    )
                }
            }
        }
    }

    if (picker) {
        PlacePickerDialog(
            title = "选择常用车站",
            vm = vm,
            ui = ui,
            onPick = {
                vm.updateHomePlace(it)
                picker = false
            },
            onDismiss = { picker = false },
        )
    }
}

@Composable
private fun SubscriptionCard(
    ui: UiColors,
    theme: RpTheme,
    sub: TrainSubscription,
    train: Train?,
    model: Model,
    now: Long,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val progress = sub.progress(now)
    val active = now >= sub.startMs && now < sub.endMs
    val startC = cst(sub.startMs)
    val endC = cst(sub.endMs)
    val title = "${sub.origin} → ${sub.destination}"
    val cls = TRAIN_CLASS_NAMES[sub.cls] ?: "旅客列车"
    val dateText = dateOfDayNum(startC.dayNum).substring(5).replace('-', '/')
    val endDayMark = if (endC.dayNum > startC.dayNum) "+${endC.dayNum - startC.dayNum}" else ""
    val phaseLabel = when {
        now < sub.startMs -> "已订阅"
        now < sub.endMs -> "正在乘坐"
        else -> "已到达"
    }
    val statusLine = when {
        now < sub.startMs -> "待发车"
        now < sub.endMs -> subscriptionStatusLine(model, sub, train, now)
        else -> "已到达"
    }
    val remaining = when {
        now < sub.startMs -> sub.startMs - now
        now < sub.endMs -> sub.endMs - now
        else -> 0L
    }
    val remainingTitle = if (active || now < sub.startMs) remainingLabel(remaining) else "已到达"
    val countdownCaption = when {
        now < sub.startMs -> "距发车"
        now < sub.endMs -> "距到达"
        else -> ""
    }
    val accent = if (active) ui.ok else ui.accent

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ui.cardSolid,
        border = BorderStroke(1.dp, ui.border),
        shadowElevation = 4.dp,
        modifier = modifier.fillMaxWidth().clickable { onOpen() },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(phaseLabel, color = if (active) ui.ok else ui.muted, fontSize = 12.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                Spacer(Modifier.weight(1f))
                Text(
                    "取消",
                    color = ui.muted,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onRemove() }
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrainBadge(sub.code, sub.cls, theme, ui, big = true, width = 64.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        color = ui.text,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "$cls · ${if (sub.isFull) "全程" else "区段"} · $dateText",
                        color = ui.muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ui.input)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column {
                        Text(
                            fmtClock(startC.minutes),
                            color = ui.text,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            sub.startStation,
                            color = ui.muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            fmtClock(endC.minutes) + endDayMark,
                            color = ui.text,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            sub.endStation,
                            color = ui.muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(ui.background.copy(alpha = 0.7f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(accent)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        statusLine,
                        color = ui.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${(progress * 100).toInt()}%",
                        color = ui.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    remainingTitle,
                    color = accent,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
                if (countdownCaption.isNotEmpty()) {
                    Text(
                        countdownCaption,
                        color = ui.muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "查看车次 ›",
                    color = ui.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
        }
    }
}

private fun findSubscriptionTrain(m: Model, sub: TrainSubscription): Train? =
    m.trains.getOrNull(sub.ti)?.takeIf { it.code == sub.code }
        ?: m.trainByCode[sub.code]?.firstOrNull { it.ti == sub.ti }
        ?: m.trainByCode[sub.code]?.firstOrNull()

private fun subscriptionStatusLine(m: Model, sub: TrainSubscription, train: Train?, now: Long): String {
    if (train == null) return "运行中"
    val rel = (now - dayStartMs(sub.day)) / 60000.0
    var i = 0
    while (i < train.n - 1 && train.arr[i + 1] <= rel) i++
    if (i >= train.n - 1) return "已达终点"
    return if (rel <= train.dep[i]) {
        "停靠 ${m.stations[train.st[i]].name}"
    } else {
        "运行中 · 下一站 ${m.stations[train.st[i + 1]].name}"
    }
}

private fun remainingLabel(ms: Long): String {
    if (ms <= 0) return "即将"
    if (ms < 60_000L) return "不到 1 分钟"
    val minutes = ms / 60_000.0
    return fmtDur(minutes)
}

@Composable
private fun SectionHeader(title: String, trailing: String, ui: UiColors, onTrailing: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(title, color = ui.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (trailing.isNotEmpty()) {
            Text(
                trailing,
                color = ui.accent,
                fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onTrailing() }.padding(horizontal = 4.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun SetupStationCard(ui: UiColors, onPick: () -> Unit, onPopular: (String) -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ui.cardSolid,
        border = BorderStroke(1.dp, ui.border),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("站内动态", color = ui.muted, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            Text("先设置一个常用车站", color = ui.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "可以是单个车站，也可以是一座城市。设置后，首页会显示当前停靠车辆的发车倒计时；没有停靠车辆时，显示下一辆的到站倒计时。",
                color = ui.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SmallButton("选择常用车站", onPick, ui, primary = true, height = 34.dp)
                Spacer(Modifier.width(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (name in listOf("北京", "上海", "广州")) {
                        SmallButton(name, { onPopular(name) }, ui, height = 28.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun StationHeroSection(
    vm: RailwayViewModel,
    ui: UiColors,
    theme: RpTheme,
    hero: BoardRow?,
    dwellingCount: Int,
    now: Long,
    today: Int,
    onOpenDwelling: (BoardRow) -> Unit,
    onOpenArrival: (BoardRow) -> Unit,
) {
    AnimatedContent(
        targetState = hero,
        transitionSpec = {
            (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 14 })
                .togetherWith(fadeOut(tween(180, easing = FastOutSlowInEasing)))
        },
        label = "home-hero",
    ) { target ->
        if (target == null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ui.cardSolid,
                border = BorderStroke(1.dp, ui.border),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
                    Text("站内动态", color = ui.muted, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    Text("未来 24 小时没有到站或发车车次。", color = ui.muted, fontSize = 13.sp)
                }
            }
        } else {
            val isDwelling = dwellingCount > 0
            TrainHero(
                vm = vm,
                ui = ui,
                theme = theme,
                row = target,
                now = now,
                today = today,
                dwelling = isDwelling,
                label = if (isDwelling) "当前停靠" else "下一辆",
                chip = when {
                    isDwelling -> "$dwellingCount 列停靠"
                    target.k == 0 -> "即将发车"
                    else -> "即将到达"
                },
                onOpen = if (isDwelling) onOpenDwelling else onOpenArrival,
            )
        }
    }
}

@Composable
private fun StatusChip(text: String, ui: UiColors) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(ui.active)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = ui.accent, fontSize = 11.sp, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrainHero(
    vm: RailwayViewModel,
    ui: UiColors,
    theme: RpTheme,
    row: BoardRow,
    now: Long,
    today: Int,
    dwelling: Boolean,
    label: String,
    chip: String,
    onOpen: (BoardRow) -> Unit,
) {
    val m = vm.model ?: return
    val t = row.t
    val station = m.stations[row.station]
    val origin = row.k == 0
    val terminal = row.k == t.n - 1
    val event = if (dwelling) row.dep else row.eventTime()
    val dateText = dayLabel(event, today)
    val arrClock = fmtClock(cst(row.arr).minutes)
    val depClock = fmtClock(cst(row.dep).minutes)
    val cls = TRAIN_CLASS_NAMES[t.cls] ?: "旅客列车"
    val meta = when {
        dwelling -> "$dateText $depClock ${station.name}发车 · $arrClock 到 · $cls"
        origin -> "$dateText $depClock ${station.name}始发 · $cls"
        terminal -> "$dateText $arrClock ${station.name}到达 · $cls"
        else -> "$dateText $arrClock ${station.name}到达 · $depClock 开 · $cls"
    }
    val countdownLabel = if (dwelling || origin) "后发车" else "后到达"
    val countdown = countdownClock(event - now)
    val countdownSize = if (countdown.length >= 7) 28.sp else 36.sp

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ui.cardSolid,
        border = BorderStroke(1.dp, ui.border),
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().clickable { onOpen(row) },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = ui.muted, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                StatusChip(chip, ui)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrainBadge(t.code, t.cls, theme, ui, big = true, width = 64.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    "${m.stations[t.st[0]].name} → ${m.stations[t.st[t.n - 1]].name}",
                    color = ui.text,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                meta,
                color = ui.muted,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InfoChip("全程 ${fmtDur(t.end - t.start)}", ui)
                InfoChip(t.stopSummary(), ui)
                InfoChip(t.endSummary(), ui)
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    countdown,
                    color = ui.ok,
                    fontSize = countdownSize,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    countdownLabel,
                    color = ui.muted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 5.dp),
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "查看车次 ›",
                    color = ui.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun InfoChip(text: String, ui: UiColors) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(ui.active)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = ui.accent, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun UpcomingTrainRow(
    vm: RailwayViewModel,
    ui: UiColors,
    theme: RpTheme,
    row: BoardRow,
    now: Long,
    today: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val m = vm.model ?: return
    val t = row.t
    val station = m.stations[row.station]
    val origin = row.k == 0
    val arrClock = fmtClock(cst(row.arr).minutes)
    val depClock = fmtClock(cst(row.dep).minutes)
    val depDay = dayLabel(row.dep, today)
    val cls = TRAIN_CLASS_NAMES[t.cls] ?: "旅客列车"
    val terminal = fmtClock(t.arr[t.n - 1].toDouble()) + plusDayMark(t.arr[t.n - 1])
    val meta = "${station.name}发车 · 全程 ${fmtDur(t.end - t.start)} · 终到 $terminal"
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ui.cardSolid,
        border = BorderStroke(1.dp, ui.border),
        modifier = modifier.fillMaxWidth().clickable { onClick() },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.width(78.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        depClock,
                        color = ui.text,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        "开",
                        color = ui.muted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(bottom = 3.dp),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    if (origin) "始发" else "$arrClock 到",
                    color = ui.muted,
                    fontSize = 14.sp,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(depDay, color = ui.muted, fontSize = 10.sp, maxLines = 1)
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrainBadge(t.code, t.cls, theme, ui, width = 56.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${m.stations[t.st[0]].name} → ${m.stations[t.st[t.n - 1]].name}",
                        color = ui.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    meta,
                    color = ui.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InfoChip(cls, ui)
                    Spacer(Modifier.width(6.dp))
                    InfoChip(t.stopSummary(), ui)
                    Spacer(Modifier.weight(1f))
                    if (row.isDwelling(now)) {
                        Text("距发车", color = ui.muted, fontSize = 10.sp, maxLines = 1)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            countdownClock(row.dep - now),
                            color = ui.accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

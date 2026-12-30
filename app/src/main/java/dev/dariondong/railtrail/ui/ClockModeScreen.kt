package dev.dariondong.railtrail.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.dariondong.railtrail.data.Train
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.dariondong.railtrail.util.WEEKDAYS
import dev.dariondong.railtrail.util.cst
import dev.dariondong.railtrail.util.dateOfDayNum
import dev.dariondong.railtrail.util.dayStartMs
import dev.dariondong.railtrail.util.fmtClock
import dev.dariondong.railtrail.util.fmtDur
import dev.dariondong.railtrail.util.weekdayOfDayNum
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

/** Landscape tracking dashboard: detailed clock/train panel on the left, big map on the right. */
@Composable
fun ClockModeScreen(vm: RailwayViewModel, onClose: () -> Unit) {
    val activity = LocalView.current.context as? Activity
    val previousFollow = remember { vm.follow }
    DisposableEffect(Unit) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val oldOrientation = activity?.requestedOrientation
        val oldBehavior = controller?.systemBarsBehavior
        val oldKeepOn = ((window?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        vm.follow = false
        if (window != null && controller != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            vm.follow = previousFollow
            activity?.requestedOrientation = oldOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            if (window != null && controller != null) {
                controller.systemBarsBehavior = oldBehavior ?: WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                controller.isAppearanceLightStatusBars = vm.theme == RpTheme.LIGHT
                controller.isAppearanceLightNavigationBars = vm.theme == RpTheme.LIGHT
                controller.show(WindowInsetsCompat.Type.systemBars())
                if (!oldKeepOn) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
    BackHandler(onBack = onClose)
    val trackedTrain = vm.selectedTrain
    LaunchedEffect(trackedTrain?.ti, vm.selectedDay, vm.viewportW, vm.viewportH) {
        if (trackedTrain != null && vm.viewportW > 0 && vm.viewportH > 0) {
            vm.fitRoute(trackedTrain, centered = true)
        }
    }
    val ui = uiColors(vm.theme)
    val base = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().background(ui.background)) {
        val sidebarWidth = (maxWidth * 0.36f).coerceIn(300.dp, 380.dp)
        Row(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1f)) {
                Column(
                    Modifier
                        .width(sidebarWidth)
                        .fillMaxHeight()
                        .background(ui.background)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(ui.ok))
                            Spacer(Modifier.width(6.dp))
                            Text("跟踪模式", color = ui.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.weight(1f))
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onClose() }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, tint = ui.muted, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("退出", color = ui.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    ClockCard(ui, Modifier.padding(horizontal = 12.dp))
                    Spacer(Modifier.height(8.dp))
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                    ) {
                        TrainDetailCard(vm, ui)
                    }
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(ui.border))
            Box(Modifier.weight(1f).fillMaxHeight()) {
                MapView(vm, Modifier.fillMaxSize())
                FocusPill(vm, trackedTrain, ui, Modifier.align(Alignment.TopEnd).padding(14.dp))
            }
        }
    }
}

@Composable
private fun ClockCard(ui: UiColors, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000L - now % 1000L)
        }
    }
    val c = cst(now)
    val time = fmtClock(c.minutes, withSeconds = true)
    val hm = time.substring(0, 5)
    val sec = time.substring(6, 8)
    val dateFull = dateOfDayNum(c.dayNum)
    val month = dateFull.substring(5, 7).trimStart('0')
    val day = dateFull.substring(8, 10).trimStart('0')
    val date = "${month}月${day}日 周${WEEKDAYS[c.weekday]}"
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF061F2C), Color(0xFF0B3C4B), Color(0xFF072833))
                    )
                )
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 11.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("北京时间", color = Color(0xFF9DBCC7), fontSize = 11.sp)
                    Spacer(Modifier.weight(1f))
                    Text(date, color = Color(0xFFAFCAD4), fontSize = 11.sp)
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        hm,
                        style = TextStyle(
                            color = Color(0xFFF6FCFF),
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif,
                            fontFeatureSettings = "tnum",
                            letterSpacing = (-1).sp
                        )
                    )
                    Spacer(Modifier.width(7.dp))
                    Box(
                        Modifier
                            .padding(bottom = 9.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.09f))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Text(
                            sec,
                            style = TextStyle(
                                color = Color(0xFF3AC9FF),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.SansSerif,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusPill(vm: RailwayViewModel, train: Train?, ui: UiColors, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Surface(
        shape = shape,
        color = ui.cardSolid.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, ui.border),
        shadowElevation = 3.dp,
        modifier = modifier
            .clip(shape)
            .clickable {
                if (vm.follow) {
                    vm.follow = false
                    train?.let { vm.fitRoute(it, centered = true) }
                } else {
                    vm.follow = true
                    vm.focusSelectedTrain()
                }
            }
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (vm.follow) ui.ok else ui.faint))
            Spacer(Modifier.width(6.dp))
            Text(
                if (vm.follow) "焦点：列车" else "焦点：全程",
                color = if (vm.follow) ui.accent else ui.muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun TrainDetailCard(vm: RailwayViewModel, ui: UiColors) {
    val train = vm.selectedTrain
    val model = vm.model
    if (train == null || model == null) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ui.cardSolid,
            border = BorderStroke(1.dp, ui.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("未选择列车", color = ui.muted, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
        }
        return
    }
    val theme = vm.theme
    val day = vm.selectedDay
    val rel = (vm.timeMs - dayStartMs(day)) / 60000.0
    val n = train.n
    val S = { k: Int -> model.stations[train.st[k]].name }
    var cur = -1
    var next = -1
    if (rel < train.start) {
        next = 0
    } else if (rel > train.end) {
        cur = n - 1
    } else {
        var i = 0
        while (i < n - 1 && train.arr[i + 1] <= rel) i++
        if (rel <= train.dep[i] || i == n - 1) {
            cur = i
            next = minOf(i + 1, n - 1)
        } else {
            next = i + 1
        }
    }
    val state = model.state(train, rel)
    val span = (train.end - train.start).takeIf { it != 0.0 } ?: 1.0
    val frac = ((rel - train.start) / span).coerceIn(0.0, 1.0)
    val percent = (frac * 100).roundToInt()
    val route = "${S(0)} → ${S(n - 1)}"
    val meta = listOfNotNull(
        TRAIN_CLASS_NAMES[train.cls],
        "全程 ${fmtDur(train.end - train.start)}",
        if (n > 2) "经停 ${n - 2} 站" else "直达",
        if (train.days.count { it } == model.dates.size) "每日开行" else "非每日开行"
    ).joinToString(" · ")
    val main = when {
        rel < train.start -> "未发车"
        rel > train.end -> "已到达 ${S(n - 1)}"
        cur >= 0 -> "停靠 ${S(cur)}"
        next >= 0 -> "运行中 · ${S(next - 1)} → ${S(next)}"
        else -> ""
    }
    val detail = when {
        rel < train.start -> "${fmtClock(train.dep[0].toDouble())} 从 ${S(0)} 始发"
        rel > train.end -> "${fmtClock(train.arr[n - 1].toDouble())} 到达终点"
        cur >= 0 -> when (cur) {
            0 -> "${fmtClock(train.dep[cur].toDouble())} 发车"
            n - 1 -> "${fmtClock(train.arr[cur].toDouble())} 到达终点"
            else -> "${fmtClock(train.arr[cur].toDouble())} 到 · ${fmtClock(train.dep[cur].toDouble())} 开"
        }
        next >= 0 -> buildString {
            state?.let { append("约 ${(it.speed / 5).roundToInt() * 5} km/h") }
            if (next in 0 until n && train.dist[next] >= 0 && state != null) {
                val left = max(0.0, (train.dist[next] - state.d) / 1000)
                if (isNotEmpty()) append(" · ")
                append("距 ${S(next)} ${if (left < 10) String.format("%.1f", left) else left.roundToInt().toString()} km")
            }
            if (isNotEmpty()) append(" · ")
            append("${fmtClock(train.arr[next].toDouble())} 到达")
        }
        else -> ""
    }
    val currentText = when {
        rel < train.start -> "始发：${S(0)}"
        cur >= 0 && next >= 0 -> "当前：${S(cur)} · 下一站：${S(next)}"
        cur >= 0 -> "当前：${S(cur)}"
        next >= 0 -> "下一站：${S(next)}"
        else -> ""
    }
    val status = when {
        rel < train.start -> "待发车"
        rel > train.end -> "已到达"
        else -> "跟踪中"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ui.cardSolid,
        border = BorderStroke(1.dp, ui.border),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(ui.input)
            ) {
                Train3DArt(train.cls, theme, ui, Modifier.fillMaxSize(), code = train.code)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrainBadge(train.code, train.cls, theme, ui, big = true)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(route, color = ui.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(1.dp))
                    Text(meta, color = ui.muted, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (status == "跟踪中") ui.ok else ui.faint))
                Spacer(Modifier.width(5.dp))
                Text(main, color = ui.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Text("${percent}%", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            if (detail.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(detail, color = ui.muted, fontSize = 11.sp, lineHeight = 15.sp)
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(ui.input)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(frac.toFloat())
                        .fillMaxHeight()
                        .background(ui.accent)
                )
            }
            Spacer(Modifier.height(6.dp))
            if (currentText.isNotEmpty()) {
                Text(currentText, color = ui.muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Text("跟踪 ${fmtClock(cst(vm.timeMs).minutes, withSeconds = true)}", color = ui.faint, fontSize = 10.sp)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border))
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("经停站", color = ui.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text("${n} 站", color = ui.faint, fontSize = 10.sp)
            }
            Spacer(Modifier.height(4.dp))
            for (k in 0 until n) {
                val passed = rel > train.dep[k]
                val isCur = k == cur
                val isNext = k == next
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isCur -> ui.accent
                                    isNext -> ui.ok
                                    passed -> ui.faint
                                    else -> ui.border
                                }
                            )
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        fmtClock((if (k == 0) train.dep[k] else train.arr[k]).toDouble()),
                        color = if (isCur) ui.accent else ui.muted,
                        fontSize = 11.sp,
                        fontWeight = if (isCur) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.width(48.dp)
                    )
                    Text(
                        S(k),
                        color = if (isCur) ui.accent else if (passed) ui.faint else ui.text,
                        fontSize = 12.sp,
                        fontWeight = if (isCur || isNext) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    val tag = when {
                        k == 0 -> "始发"
                        k == n - 1 -> "终到"
                        isCur -> "当前"
                        isNext -> "下一站"
                        else -> ""
                    }
                    if (tag.isNotEmpty()) {
                        Text(tag, color = if (isCur) ui.accent else if (isNext) ui.ok else ui.faint, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

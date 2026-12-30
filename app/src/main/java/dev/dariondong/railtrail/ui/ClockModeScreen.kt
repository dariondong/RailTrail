package dev.dariondong.railtrail.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.dariondong.railtrail.data.stationPosition
import dev.dariondong.railtrail.util.WEEKDAYS
import dev.dariondong.railtrail.util.cst
import dev.dariondong.railtrail.util.dateOfDayNum
import dev.dariondong.railtrail.util.dayStartMs
import dev.dariondong.railtrail.util.fmtClock
import kotlinx.coroutines.delay

/** Landscape tracking dashboard: large map on the left, clock and train card on the right. */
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
        vm.follow = true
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
    val ui = uiColors(vm.theme)
    val base = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().background(ui.background)) {
        val sidebarWidth = (maxWidth * 0.34f).coerceIn(280.dp, 360.dp)
        Row(Modifier.fillMaxSize()) {
            MapView(vm, Modifier.weight(1f).fillMaxHeight())
            Box(Modifier.width(1.dp).fillMaxHeight().background(ui.border))
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1f)) {
                Column(
                    Modifier
                        .width(sidebarWidth)
                        .fillMaxHeight()
                        .background(ui.background)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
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
                    Spacer(Modifier.height(8.dp))
                    ClockCard(ui)
                    Spacer(Modifier.height(8.dp))
                    TrainCard(vm, ui)
                }
            }
        }
    }
}

@Composable
private fun ClockCard(ui: UiColors) {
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
    val date = "${dateOfDayNum(c.dayNum)} 星期${WEEKDAYS[c.weekday]}"
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ui.cardSolid,
        border = BorderStroke(1.dp, ui.border),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)) {
            Text("北京时间", color = ui.muted, fontSize = 11.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    hm,
                    style = TextStyle(
                        color = ui.text,
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif,
                        fontFeatureSettings = "tnum",
                        letterSpacing = (-1).sp
                    )
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    sec,
                    style = TextStyle(
                        color = ui.accent,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.SansSerif,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.padding(bottom = 7.dp)
                )
            }
            Text(date, color = ui.muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun TrainCard(vm: RailwayViewModel, ui: UiColors) {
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
    val leg = vm.selectedLeg
    val startK = leg?.getOrNull(0) ?: 0
    val endK = leg?.getOrNull(1) ?: (train.n - 1)
    val startMs = dayStartMs(vm.selectedDay) + (train.dep[startK] * 60000).toLong()
    val endMs = dayStartMs(vm.selectedDay) + (train.arr[endK] * 60000).toLong()
    val position = stationPosition(model, train, vm.selectedDay, startK, endK, startMs, endMs, vm.timeMs)
    val span = (endMs - startMs).takeIf { it > 0L } ?: 1L
    val frac = ((vm.timeMs - startMs).toFloat() / span).coerceIn(0f, 1f)
    val percent = (frac * 100).toInt()
    val status = when {
        vm.timeMs < startMs -> "待发车"
        vm.timeMs >= endMs -> "已到达"
        else -> "跟踪中"
    }
    val route = "${model.stations[train.st[0]].name} → ${model.stations[train.st[train.n - 1]].name}"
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
                    .height(72.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(ui.input)
            ) {
                Train3DArt(train.cls, vm.theme, ui, Modifier.fillMaxSize(), code = train.code)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrainBadge(train.code, train.cls, vm.theme, ui, big = true)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(route, color = ui.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(1.dp))
                    Text(TRAIN_CLASS_NAMES[train.cls] ?: "旅客列车", color = ui.muted, fontSize = 11.sp, maxLines = 1)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (position != null) "当前：${position.current} · 下一站：${position.next ?: "终到"}" else "位置不可用",
                color = ui.muted,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("进度", color = ui.faint, fontSize = 10.sp)
                Spacer(Modifier.weight(1f))
                Text("$percent%", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(ui.input)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .background(ui.accent)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (status == "跟踪中") ui.ok else ui.faint))
                Spacer(Modifier.width(5.dp))
                Text(status, color = if (status == "跟踪中") ui.accent else ui.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text("跟踪 ${fmtClock(cst(vm.timeMs).minutes, withSeconds = true)}", color = ui.faint, fontSize = 10.sp)
            }
        }
    }
}

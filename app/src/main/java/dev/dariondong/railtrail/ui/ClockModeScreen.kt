package dev.dariondong.railtrail.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.dariondong.railtrail.R
import dev.dariondong.railtrail.data.Model
import dev.dariondong.railtrail.data.Train
import dev.dariondong.railtrail.data.stationPosition
import dev.dariondong.railtrail.util.WEEKDAYS
import dev.dariondong.railtrail.util.cst
import dev.dariondong.railtrail.util.dateOfDayNum
import dev.dariondong.railtrail.util.dayStartMs
import dev.dariondong.railtrail.util.fmtClock
import kotlinx.coroutines.delay

/** Full-screen landscape clock that follows the selected train. */
@Composable
fun ClockModeScreen(vm: RailwayViewModel, onClose: () -> Unit) {
    val activity = LocalView.current.context as? Activity
    DisposableEffect(Unit) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val oldOrientation = activity?.requestedOrientation
        val oldBehavior = controller?.systemBarsBehavior
        val oldKeepOn = ((window?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (window != null && controller != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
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

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000L - now % 1000L)
        }
    }
    val c = cst(now)
    val clock = fmtClock(c.minutes, withSeconds = true)
    val hourMinute = clock.substring(0, 5)
    val seconds = clock.substring(6, 8)
    val dateText = "${dateOfDayNum(c.dayNum)} 星期${WEEKDAYS[c.weekday]}"
    val ui = uiColors(RpTheme.DARK)
    val train = vm.selectedTrain
    val model = vm.model
    val day = vm.selectedDay
    val leg = vm.selectedLeg
    val startK = leg?.getOrNull(0) ?: 0
    val endK = leg?.getOrNull(1) ?: ((train?.n ?: 1) - 1)
    val startMs = train?.let { dayStartMs(day) + (it.dep[startK] * 60000).toLong() }
    val endMs = train?.let { dayStartMs(day) + (it.arr[endK] * 60000).toLong() }
    val position = if (train != null && model != null && startMs != null && endMs != null) {
        stationPosition(model, train, day, startK, endK, startMs, endMs, vm.timeMs)
    } else {
        null
    }
    val status = when {
        train == null -> "未选择列车"
        vm.timeMs < startMs!! -> "待发车"
        vm.timeMs >= endMs!! -> "已到达"
        else -> "跟踪中"
    }
    val base = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1f)) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF03121A), Color(0xFF072B37), Color(0xFF0A3A49))
                    )
                )
        ) {
            val h = maxHeight.value
            val clockSp = (h * 0.37f).sp
            val secondSp = (h * 0.095f).sp
            val dateSp = (h * 0.050f).sp
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp, vertical = 14.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painterResource(R.drawable.ic_logo),
                        contentDescription = null,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("RailTrail", color = Color(0xFFF2FAFD), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(12.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF123946))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF22C55E)))
                            Spacer(Modifier.width(6.dp))
                            Text("跟踪模式", color = Color(0xFF8EE8FF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { onClose() }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null, tint = Color(0xFFE8F3F8), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("退出", color = Color(0xFFE8F3F8), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            hourMinute,
                            style = TextStyle(
                                color = Color(0xFFF6FCFF),
                                fontSize = clockSp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.SansSerif,
                                fontFeatureSettings = "tnum",
                                letterSpacing = (-2).sp
                            )
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            seconds,
                            style = TextStyle(
                                color = Color(0xFF3AC9FF),
                                fontSize = secondSp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.SansSerif,
                                fontFeatureSettings = "tnum"
                            ),
                            modifier = Modifier.padding(bottom = (h * 0.025f).dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(dateText, color = Color(0xFFB6C8D3), fontSize = dateSp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text("北京时间", color = Color(0xFF6F8B98), fontSize = 13.sp)
                }
                TrackingStrip(
                    vm = vm,
                    train = train,
                    model = model,
                    position = position,
                    status = status,
                    ui = ui
                )
            }
        }
    }
}

@Composable
private fun TrackingStrip(
    vm: RailwayViewModel,
    train: Train?,
    model: Model?,
    position: dev.dariondong.railtrail.data.StationPosition?,
    status: String,
    ui: UiColors,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF061820).copy(alpha = 0.82f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        if (train == null || model == null) {
            Row(
                Modifier.fillMaxWidth().height(76.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text("未选择列车 · 返回地图选择一趟列车后进入跟踪模式", color = Color(0xFF9FB4C0), fontSize = 14.sp)
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Train3DArt(
                    cls = train.cls,
                    theme = RpTheme.DARK,
                    ui = ui,
                    modifier = Modifier.width(210.dp).height(72.dp),
                    code = train.code
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TrainBadge(train.code, train.cls, RpTheme.DARK, ui, big = true)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${model.stations[train.st[0]].name} → ${model.stations[train.st[train.n - 1]].name}",
                            color = Color(0xFFF0F8FC),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (position != null) {
                            "当前：${position.current} · 下一站：${position.next ?: "终到"}"
                        } else {
                            TRAIN_CLASS_NAMES[train.cls] ?: "旅客列车"
                        },
                        color = Color(0xFF9DB4C1),
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (status == "跟踪中") Color(0xFF22C55E) else Color(0xFF8AA2AF)))
                        Spacer(Modifier.width(5.dp))
                        Text(status, color = if (status == "跟踪中") Color(0xFF8EE8FF) else Color(0xFFB6C8D3), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("跟踪时间 ${fmtClock(cst(vm.timeMs).minutes, withSeconds = true)}", color = Color(0xFF6F8B98), fontSize = 11.sp)
                }
            }
        }
    }
}

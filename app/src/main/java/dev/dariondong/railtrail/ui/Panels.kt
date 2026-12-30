package dev.dariondong.railtrail.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import dev.dariondong.railtrail.data.Leg
import dev.dariondong.railtrail.data.Model
import dev.dariondong.railtrail.data.Place
import dev.dariondong.railtrail.data.SubscriptionStore
import dev.dariondong.railtrail.data.TrainSubscription
import dev.dariondong.railtrail.data.StationPosition
import dev.dariondong.railtrail.data.TransferOption
import dev.dariondong.railtrail.data.stationPosition
import dev.dariondong.railtrail.util.DAY
import dev.dariondong.railtrail.util.WEEKDAYS
import dev.dariondong.railtrail.util.cst
import dev.dariondong.railtrail.util.dateOfDayNum
import dev.dariondong.railtrail.util.dayStartMs
import dev.dariondong.railtrail.util.fmtClock
import dev.dariondong.railtrail.util.fmtDur
import dev.dariondong.railtrail.util.weekdayOfDayNum
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrainPanel(vm: RailwayViewModel, ui: UiColors, modifier: Modifier = Modifier) {
    val m = vm.model ?: return
    val t = vm.selectedTrain ?: return
    val theme = vm.theme
    val day = vm.selectedDay
    val time = vm.timeMs
    val rel = (time - dayStartMs(day)) / 60000.0
    val leg = vm.selectedLeg
    val st = m.state(t, rel)
    val S = { k: Int -> m.stations[t.st[k]].name }
    val ctx = LocalContext.current
    var showSubscribe by remember { mutableStateOf(false) }
    var showRail by remember { mutableStateOf(false) }
    val existingSubscription = vm.subscriptionFor(t, day)
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(ctx, "已保存订阅，但通知权限未开启，实时进度不会出现在通知栏", Toast.LENGTH_LONG).show()
        }
        vm.refreshSubscriptionService()
    }

    var cur = -1
    var next = -1
    var main = ""
    var sub = ""
    if (rel < t.start) {
        val wait = t.start - rel
        main = "未发车 · ${fmtClock(t.dep[0].toDouble())} 从 ${S(0)} 始发"
        sub = if (wait < 1440 * 2) "距发车还有 ${fmtDur(wait)}" else "${dateOfDayNum(day)} 始发"
        next = 0
    } else if (rel > t.end) {
        main = "已到达 ${S(t.n - 1)}"
        sub = "${fmtClock(t.arr[t.n - 1].toDouble())} 到达，全程 ${fmtDur(t.end - t.start)}"
        cur = t.n
    } else {
        var i = 0
        while (i < t.n - 1 && t.arr[i + 1] <= rel) i++
        if (rel <= t.dep[i] || i == t.n - 1) {
            cur = i
            next = i + 1
            main = "停靠 ${S(i)}"
            sub = when (i) {
                0 -> "${fmtClock(t.dep[i].toDouble())} 发车"
                t.n - 1 -> "${fmtClock(t.arr[i].toDouble())} 到达终点"
                else -> "${fmtClock(t.arr[i].toDouble())} 到 · ${fmtClock(t.dep[i].toDouble())} 开（还有 ${max(0, kotlin.math.ceil(t.dep[i] - rel).toInt())} 分钟）"
            }
        } else {
            cur = -1
            next = i + 1
            val spd = st?.let { (it.speed / 5).roundToInt() * 5 }
            main = "运行中 · ${S(i)} → ${S(i + 1)}"
            val left = if (t.dist[i + 1] >= 0 && st != null) max(0.0, (t.dist[i + 1] - st.d) / 1000) else null
            val dirTxt = if (left != null) "距 ${S(i + 1)} ${if (left < 10) String.format("%.1f", left) else left.roundToInt().toString()} km" else "位置不可用"
            val speedTxt = if (spd != null) "约 $spd km/h · " else ""
            sub = "$speedTxt$dirTxt · ${fmtClock(t.arr[i + 1].toDouble())} 到达"
        }
    }

    val span = (t.end - t.start).takeIf { it != 0.0 } ?: 1.0
    val frac = ((rel - t.start) / span).coerceIn(0.0, 1.0)

    val runsAll = t.days.count { it } == m.dates.size
    val subtitle = "${TRAIN_CLASS_NAMES[t.cls] ?: "旅客列车"}${if (t.codes.contains('/')) " · 车次 ${t.codes}" else ""} · 全程 ${fmtDur(t.end - t.start)} · ${if (runsAll) "每日开行" else "非每日开行"}"
    val legInfo = if (leg != null) m.leg(t, day, leg[0], leg[1]) else null

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = ui.cardSolid,
        border = androidx.compose.foundation.BorderStroke(1.dp, ui.border),
        shadowElevation = 10.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrainBadge(t.code, t.cls, theme, ui, big = true)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${S(0)} → ${S(t.n - 1)}",
                        color = ui.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle,
                        color = ui.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    RailReInlineLine(
                        trainCode = t.code,
                        ui = ui,
                        showEmpty = true,
                        onClick = { showRail = true },
                    )
                }
                Text(
                    "回到现在",
                    color = ui.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { vm.goLive() }
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                )
                Text(
                    "分享",
                    color = ui.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { ShareCard.share(ctx, vm) }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
                Spacer(Modifier.width(2.dp))
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { vm.clearSelection() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("×", color = ui.muted, fontSize = 22.sp)
                }
            }
            if (leg != null && vm.od.from != null && vm.od.to != null) {
                Text(
                    "‹ 返回「${vm.od.from!!.text} → ${vm.od.to!!.text}」查询结果",
                    color = ui.accent,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .padding(start = 14.dp, end = 14.dp, bottom = 6.dp)
                        .clickable { vm.openOdPanel() },
                )
            }
            Column(
                Modifier
                    .padding(horizontal = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ui.input)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("当前状态", color = ui.muted, fontSize = 11.sp)
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ui.active)
                            .clickable { vm.cycleDay() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("${dateOfDayNum(day)} 始发 ▾", color = ui.accent, fontSize = 10.sp)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(main, color = ui.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(2.dp))
                        Text(sub, color = ui.muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(6.dp))
                    Train3DArt(
                        cls = t.cls,
                        theme = theme,
                        ui = ui,
                        modifier = Modifier.width(104.dp).height(34.dp),
                    )
                }
                if (leg != null && legInfo != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "乘车区间：${S(leg[0])} ${fmtClock(t.dep[leg[0]].toDouble())} → ${S(leg[1])} ${fmtClock(t.arr[leg[1]].toDouble())} · ${fmtDur(legInfo.dur)}${legInfo.km?.let { " · ${it.roundToInt()} km" } ?: ""}",
                        color = ui.accent2,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val scrub: (Float, Int) -> Unit = { x, width ->
                if (width > 0) {
                    val f = (x / width).coerceIn(0f, 1f)
                    val minute = t.start + (t.end - t.start) * f
                    vm.setTime(dayStartMs(day) + (minute * 60000.0).toLong(), keepPlaying = false)
                }
            }
            Box(
                Modifier
                    .padding(start = 14.dp, end = 14.dp, top = 4.dp)
                    .fillMaxWidth()
                    .height(24.dp)
                    .pointerInput(t, day) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            scrub(down.position.x, size.width)
                            drag(down.id) { change ->
                                scrub(change.position.x, size.width)
                                change.consume()
                            }
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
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
                            .clip(RoundedCornerShape(3.dp))
                            .background(ui.accent)
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${fmtClock(t.dep[0].toDouble())} ${S(0)}",
                    color = ui.faint,
                    fontSize = 10.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${(frac * 100).roundToInt()}%",
                    color = ui.accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                Text(
                    "${S(t.n - 1)} ${fmtClock(t.arr[t.n - 1].toDouble())}${plusDayMark(t.arr[t.n - 1])}",
                    color = ui.faint,
                    fontSize = 10.sp,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
            FlowRow(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SmallButton(
                    text = if (leg != null) "▶ 回放乘车区间" else "▶ 回放全程",
                    onClick = { vm.startPlayback() },
                    ui = ui,
                    primary = true,
                )
                SmallButton(
                    text = if (existingSubscription != null) "已订阅" else "订阅",
                    onClick = { showSubscribe = true },
                    ui = ui,
                    selected = existingSubscription != null,
                    enabled = existingSubscription != null || rel <= t.end,
                )
                SmallButton("跟随", { vm.toggleFollow() }, ui, selected = vm.follow)
                SmallButton("大时钟", { vm.clockMode = true }, ui, selected = vm.clockMode)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border))
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("经停站", color = ui.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    if (vm.trainPanelExpanded) "收起时刻表" else "展开时刻表",
                    color = ui.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { vm.toggleTrainPanelExpanded() }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
            val listState = rememberLazyListState()
            LaunchedEffect(t, day, cur, next) {
                val idx = when {
                    cur in 0 until t.n -> cur
                    next in 0 until t.n -> next
                    else -> -1
                }
                if (idx >= 0) listState.animateScrollToItem(idx)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = if (vm.trainPanelExpanded) 10000.dp else 0.dp),
            ) {
                items(t.n) { k ->
                    val s = m.stations[t.st[k]]
                    val isCur = k == cur
                    val isNext = k == next
                    val passed = rel > t.dep[k] && k != cur
                    val inLegEndpoint = leg != null && (k == leg[0] || k == leg[1])
                    val rowBg = when {
                        isCur -> ui.active
                        inLegEndpoint -> Color(0x14FFE066)
                        else -> Color.Transparent
                    }
                    val textColor = when {
                        isNext -> ui.accent
                        passed -> ui.rowPassed
                        else -> ui.text
                    }
                    val km = if (t.dist[k] >= 0 && t.anchors.isNotEmpty()) {
                        ((t.dist[k] - t.dist[t.anchors[0]]) / 1000).roundToInt().toString()
                    } else ""
                    val meta = buildString {
                        when {
                            k == 0 -> append("始发")
                            k == t.n - 1 -> append("终到")
                            else -> append("停留 ${t.dep[k] - t.arr[k]} 分")
                        }
                        if (km.isNotEmpty()) append(" · 累计 $km km")
                        if (s.flag == 2) append(" · 位置推算")
                        if (s.flag == 0) append(" · 无坐标")
                    }
                    val dotColor = when {
                        isCur -> ui.accent
                        isNext -> ui.accent.copy(alpha = 0.55f)
                        passed -> ui.faint
                        else -> ui.border
                    }
                    val lineColor = if (passed || isCur) ui.accent.copy(alpha = 0.35f) else ui.border.copy(alpha = 0.6f)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .background(rowBg)
                            .clickable {
                                val base = dayStartMs(day)
                                val ms = base + (if (k == 0) t.dep[k] - 1 else t.arr[k]) * 60000L
                                vm.setTime(ms)
                                if (s.lon != null && s.lat != null) vm.flyTo(s.lon, s.lat, max(vm.camera.zoom, 9.0))
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.width(58.dp).padding(start = 12.dp, top = 7.dp, bottom = 7.dp)) {
                            Text(
                                if (k == 0) "始发" else fmtClock(t.arr[k].toDouble()) + plusDayMark(t.arr[k]) + " 到",
                                color = textColor,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (k == t.n - 1) "终到" else fmtClock(t.dep[k].toDouble()) + plusDayMark(t.dep[k]) + " 开",
                                color = ui.muted,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                        Box(
                            Modifier.width(16.dp).fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.width(2.dp).fillMaxHeight().background(lineColor))
                            Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                        }
                        Column(Modifier.weight(1f).padding(top = 7.dp, bottom = 7.dp, end = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    s.name,
                                    color = if (s.flag != 1) ui.muted else textColor,
                                    fontSize = 13.sp,
                                    fontWeight = if (isCur) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (leg != null && k == leg[0]) Tag("上车", ui)
                                if (leg != null && k == leg[1]) Tag("下车", ui)
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                meta,
                                color = ui.faint,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border.copy(alpha = 0.5f)))
                }
            }
        }
    }

    if (showRail) {
        RailReLookupDialog(
            ui = ui,
            initialMode = "train",
            initialQuery = t.code,
            onDismiss = { showRail = false },
        )
    }

    if (showSubscribe) {
        SubscriptionDialog(
            vm = vm,
            t = t,
            day = day,
            existing = existingSubscription,
            ui = ui,
            onDismiss = { showSubscribe = false },
            onSubscribe = { sub ->
                vm.addOrUpdateSubscription(sub)
                showSubscribe = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    vm.refreshSubscriptionService()
                }
            },
            onRemove = { id ->
                vm.removeSubscription(id)
                showSubscribe = false
            },
        )
    }
}

@Composable
private fun SubscriptionDialog(
    vm: RailwayViewModel,
    t: dev.dariondong.railtrail.data.Train,
    day: Int,
    existing: TrainSubscription?,
    ui: UiColors,
    onDismiss: () -> Unit,
    onSubscribe: (TrainSubscription) -> Unit,
    onRemove: (String) -> Unit,
) {
    val m = vm.model ?: return
    val S = { k: Int -> m.stations[t.st[k]].name }
    var full by remember { mutableStateOf(existing?.isFull ?: (vm.selectedLeg == null)) }
    var pickStart by remember { mutableStateOf(true) }
    var start by remember { mutableStateOf(existing?.startK ?: vm.selectedLeg?.getOrNull(0) ?: 0) }
    var end by remember { mutableStateOf(existing?.endK ?: vm.selectedLeg?.getOrNull(1) ?: (t.n - 1)) }
    val maxStart = (t.n - 2).coerceAtLeast(0)
    val effStart = if (full) 0 else start.coerceIn(0, maxStart)
    val effEnd = if (full) t.n - 1 else end.coerceIn((effStart + 1).coerceAtMost(t.n - 1), t.n - 1)
    val runs = m.runsOnDay(t, day)
    val summary = if (full) {
        "全程 · ${fmtClock(t.dep[0].toDouble())} ${S(0)} → ${fmtClock(t.arr[t.n - 1].toDouble())} ${S(t.n - 1)} · ${fmtDur(t.end - t.start)}"
    } else {
        "${S(effStart)} ${fmtClock(t.dep[effStart].toDouble())} → ${S(effEnd)} ${fmtClock(t.arr[effEnd].toDouble())} · ${fmtDur((t.arr[effEnd] - t.dep[effStart]).toDouble())}"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ui.cardSolid,
            border = androidx.compose.foundation.BorderStroke(1.dp, ui.border),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("订阅 ${t.code}", color = ui.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${S(0)} → ${S(t.n - 1)} · ${dateOfDayNum(day)}",
                    color = ui.muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton("全程", { full = true }, ui, selected = full, height = 32.dp)
                    SmallButton("部分路段", { full = false }, ui, selected = !full, height = 32.dp)
                }
                if (!full) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StopChoice(
                            label = "上车站",
                            station = S(effStart),
                            time = "${fmtClock(t.dep[effStart].toDouble())} 开",
                            active = pickStart,
                            ui = ui,
                            modifier = Modifier.weight(1f),
                            onClick = { pickStart = true },
                        )
                        StopChoice(
                            label = "下车站",
                            station = S(effEnd),
                            time = "${fmtClock(t.arr[effEnd].toDouble())} 到",
                            active = !pickStart,
                            ui = ui,
                            modifier = Modifier.weight(1f),
                            onClick = { pickStart = false },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "点选经停站设置${if (pickStart) "上车站" else "下车站"}",
                        color = ui.muted,
                        fontSize = 10.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    val listState = rememberLazyListState(
                        initialFirstVisibleItemIndex = (minOf(effStart, effEnd) - 2).coerceAtLeast(0)
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 236.dp),
                    ) {
                        items(t.n) { k ->
                            val inRange = k in effStart..effEnd
                            val bg = when {
                                k == effStart || k == effEnd -> ui.active.copy(alpha = 0.75f)
                                inRange -> ui.active.copy(alpha = 0.35f)
                                else -> Color.Transparent
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(bg)
                                    .clickable {
                                        if (pickStart) {
                                            val ns = k.coerceAtMost(t.n - 2)
                                            start = ns
                                            if (end <= ns) end = ns + 1
                                            pickStart = false
                                        } else {
                                            val ne = k.coerceAtLeast(1)
                                            end = ne
                                            if (start >= ne) start = (ne - 1).coerceAtLeast(0)
                                            pickStart = false
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${k + 1}", color = ui.faint, fontSize = 11.sp, modifier = Modifier.width(22.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            S(k),
                                            color = ui.text,
                                            fontSize = 14.sp,
                                            fontWeight = if (k == effStart || k == effEnd) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (k == effStart) Tag("上车", ui)
                                        if (k == effEnd) Tag("下车", ui)
                                    }
                                    Text(
                                        "${if (k == 0) "始发" else fmtClock(t.arr[k].toDouble()) + " 到"} · ${if (k == t.n - 1) "终到" else fmtClock(t.dep[k].toDouble()) + " 开"} · 累计 ${if (t.dist[k] >= 0 && t.anchors.isNotEmpty()) ((t.dist[k] - t.dist[t.anchors[0]]) / 1000).roundToInt() else 0} km",
                                        color = ui.muted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border.copy(alpha = 0.5f)))
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    if (runs) summary else "该日期该车次不开行",
                    color = if (runs) ui.text else ui.danger,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (existing != null) {
                    Spacer(Modifier.height(8.dp))
                    Text("已订阅此车次，确认将替换当前区间。", color = ui.muted, fontSize = 11.sp)
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (existing != null) {
                        Text(
                            "取消订阅",
                            color = ui.danger,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onRemove(existing.id) }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    SmallButton("关闭", onDismiss, ui)
                    Spacer(Modifier.width(8.dp))
                    SmallButton(
                        text = "确认订阅",
                        onClick = {
                            SubscriptionStore.fromTrain(m, t, day, effStart, effEnd)?.let(onSubscribe)
                        },
                        ui = ui,
                        primary = true,
                        enabled = runs,
                    )
                }
            }
        }
    }
}

@Composable
private fun StopPicker(
    label: String,
    selected: Int,
    options: List<Int>,
    name: (Int) -> String,
    ui: UiColors,
    onPick: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ui.input)
                .clickable { open = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = ui.muted, fontSize = 12.sp)
            Spacer(Modifier.width(10.dp))
            Text(
                name(selected),
                color = ui.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("▾", color = ui.muted, fontSize = 12.sp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (k in options) {
                DropdownMenuItem(
                    text = { Text(name(k), color = ui.text, fontSize = 14.sp) },
                    onClick = {
                        open = false
                        onPick(k)
                    },
                )
            }
        }
    }
}

@Composable
private fun StopChoice(
    label: String,
    station: String,
    time: String,
    active: Boolean,
    ui: UiColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) ui.active else ui.input)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, color = if (active) ui.accent else ui.muted, fontSize = 10.sp)
        Spacer(Modifier.height(2.dp))
        Text(
            station,
            color = ui.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(time, color = ui.muted, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun Tag(text: String, ui: UiColors) {
    Box(
        Modifier
            .padding(start = 4.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(ui.accent2)
            .padding(horizontal = 3.dp, vertical = 1.dp)
    ) {
        Text(text, color = Color(0xFF111111), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun StationPanel(
    vm: RailwayViewModel,
    ui: UiColors,
    modifier: Modifier = Modifier,
    onOdFrom: (Int) -> Unit = { vm.odStartFromStation(it) },
    onOdTo: (Int) -> Unit = { vm.odEndAtStation(it) },
) {
    val m = vm.model ?: return
    val si = vm.selectedStation ?: return
    val shareContext = LocalContext.current
    val s = m.stations[si]
    val theme = vm.theme
    val now = vm.timeMs
    val dayNum = cst(now).dayNum
    val rows = remember(si, dayNum, m) { computeBoardRows(m, si, dayNum) }
    val dayStr = dateOfDayNum(dayNum)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ui.cardSolid,
        border = androidx.compose.foundation.BorderStroke(1.dp, ui.border),
        shadowElevation = 10.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 8.dp)) {
                PanelHeader("${s.name}站", ui, { vm.clearSelection() }, onNow = { vm.goLive() })
                MutedText(
                    listOfNotNull(
                        s.city.takeIf { it.isNotEmpty() },
                        if (s.tele.isNotEmpty()) "电报码 ${s.tele}" else null,
                        "日均 ${s.rank} 趟停靠",
                        if (s.flag == 2) "位置为推算" else null,
                    ).joinToString(" · "),
                    ui, 12, Modifier.padding(top = 4.dp),
                )
                MutedText("$dayStr 共 ${rows.size} 趟（点击车次查看）", ui, 12, Modifier.padding(top = 2.dp))
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallButton("从这里出发", { onOdFrom(si) }, ui)
                    SmallButton("到这里", { onOdTo(si) }, ui)
                    SmallButton("分享", { ShareCard.shareStation(shareContext, vm, si) }, ui)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border))
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp)) {
                Text("车次", color = ui.faint, fontSize = 10.sp, modifier = Modifier.width(52.dp))
                Text("始发 → 终到", color = ui.faint, fontSize = 10.sp, modifier = Modifier.weight(1f))
                Text("到达", color = ui.faint, fontSize = 10.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.Center)
                Text("发车", color = ui.faint, fontSize = 10.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.Center)
                Text("状态", color = ui.faint, fontSize = 10.sp, modifier = Modifier.width(62.dp), textAlign = TextAlign.End)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
            ) {
                if (rows.isEmpty()) {
                    item { Box(Modifier.padding(16.dp)) { MutedText("当日没有经停车次", ui, 12) } }
                }
                itemsIndexed(rows, key = { i, r -> "$i-${r.t.code}-${r.k}" }) { _, r ->
                    val t = r.t
                    val gone = now > r.dep
                    val at = now >= r.arr && now <= r.dep
                    val status = when {
                        gone -> if (r.k == t.n - 1) "已到达" else "已开"
                        at -> "停靠中"
                        else -> {
                            val mins = ((r.arr - now) / 60000.0).roundToInt()
                            if (mins <= 60) "$mins 分钟后${if (r.k == 0) "发车" else "到"}" else ""
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (at) ui.active else Color.Transparent)
                            .alpha(if (gone) 0.5f else 1f)
                            .clickable { vm.selectTrain(t, r.day) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(52.dp)) { TrainBadge(t.code, t.cls, theme, ui) }
                        Text(
                            "${m.stations[t.st[0]].name} → ${m.stations[t.st[t.n - 1]].name}",
                            color = ui.muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(if (r.k == 0) "始发" else fmtClock(t.arr[r.k].toDouble()), color = ui.text, fontSize = 11.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.Center, maxLines = 1)
                        Text(if (r.k == t.n - 1) "终到" else fmtClock(t.dep[r.k].toDouble()), color = ui.text, fontSize = 11.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.Center, maxLines = 1)
                        Text(status, color = ui.muted, fontSize = 10.sp, modifier = Modifier.width(62.dp), textAlign = TextAlign.End, maxLines = 1)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border.copy(alpha = 0.5f)))
                }
            }
        }
    }
}

private fun fmtOdDate(day: Int, nowDay: Int): String {
    val date = dateOfDayNum(day)
    val mo = date.substring(5, 7).toInt()
    val d = date.substring(8, 10).toInt()
    val diff = day - nowDay
    val rel = when (diff) {
        0 -> "（今天）"
        1 -> "（明天）"
        2 -> "（后天）"
        else -> ""
    }
    return "${mo}月${d}日 周${WEEKDAYS[weekdayOfDayNum(day)]}$rel"
}

private fun hmOf(ms: Long): String = fmtClock(cst(ms).minutes.toDouble())

private fun plusDay(ms: Long, d0: Long): String {
    val n = ((ms - d0) / DAY).toInt()
    return if (n > 0) "+$n" else ""
}

private fun odFilterMatches(t: dev.dariondong.railtrail.data.Train, filter: String): Boolean = when (filter) {
    "all" -> true
    "GC" -> t.cls == 'G' || t.cls == 'C'
    "D" -> t.cls == 'D'
    else -> t.cls != 'G' && t.cls != 'C' && t.cls != 'D'
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OdPanel(
    vm: RailwayViewModel,
    ui: UiColors,
    modifier: Modifier = Modifier,
    showClose: Boolean = true,
    onPickLeg: (Leg) -> Unit = { vm.pickOdLeg(it) },
) {
    val m = vm.model ?: return
    val od = vm.od
    val theme = vm.theme
    var picker by remember { mutableStateOf<Int?>(null) }
    val nowDay = cst(vm.timeMs).dayNum
    val day = od.day ?: nowDay
    val context = androidx.compose.ui.platform.LocalContext.current

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ui.cardSolid,
        border = androidx.compose.foundation.BorderStroke(1.dp, ui.border),
        shadowElevation = 10.dp,
    ) {
        LazyColumn(Modifier.fillMaxWidth().fillMaxHeight()) {
            item {
                Column(Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)) {
                    PanelHeader("站到站查询", ui, { vm.clearSelection() }, showClose = showClose, onNow = { vm.goLive() })
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PlaceField("出发", od.from?.text ?: "", "车站或城市，如 北京、bjn", ui) { picker = 0 }
                            PlaceField("到达", od.to?.text ?: "", "车站或城市，如 上海虹桥", ui) { picker = 1 }
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .height(68.dp)
                                .width(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ui.input)
                                .border(1.dp, ui.border, RoundedCornerShape(8.dp))
                                .clickable { vm.swapOd() },
                            contentAlignment = Alignment.Center,
                        ) { Text("⇅", color = ui.muted, fontSize = 18.sp) }
                    }
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmallButton("‹", { vm.setOdDay(day - 1) }, ui, height = 28.dp)
                        Spacer(Modifier.width(4.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(ui.input)
                                .border(1.dp, ui.border, RoundedCornerShape(7.dp))
                                .clickable {
                                    val ld = java.time.LocalDate.ofEpochDay(day.toLong())
                                    android.app.DatePickerDialog(
                                        context,
                                        { _, y, mo, dd -> vm.setOdDay(java.time.LocalDate.of(y, mo + 1, dd).toEpochDay().toInt()) },
                                        ld.year, ld.monthValue - 1, ld.dayOfMonth
                                    ).show()
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) { Text(dateOfDayNum(day), color = ui.text, fontSize = 12.sp) }
                        Spacer(Modifier.width(4.dp))
                        SmallButton("›", { vm.setOdDay(day + 1) }, ui, height = 28.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            fmtOdDate(day, nowDay).substringAfter(" "),
                            color = ui.muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        SmallButton("查询", { vm.runOd() }, ui, primary = true, height = 28.dp)
                    }
                    val directCount = od.direct?.size ?: 0
                    if (directCount >= 2 && od.resultTab != "transfer") {
                        FlowRow(
                            modifier = Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val filters = listOf("all" to "全部", "GC" to "高铁/城际", "D" to "动车", "P" to "普速")
                            for ((k, n) in filters) {
                                SmallButton(n, { vm.setOdFilter(k) }, ui, selected = od.filter == k, height = 26.dp)
                            }
                            val sorts = listOf("dep" to "发车早", "arr" to "到达早", "dur" to "历时短")
                            for ((k, n) in sorts) {
                                SmallButton(n, { vm.setOdSort(k) }, ui, selected = od.sort == k, height = 26.dp)
                            }
                        }
                    }
                }
            }
            if (od.loading) {
                item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("正在查询时刻…", color = ui.muted, fontSize = 12.sp)
                    }
                }
            }
            val direct = od.direct
            if (direct != null) {
                val list = direct.filter { odFilterMatches(it.t, od.filter) }.let { l ->
                    when (od.sort) {
                        "arr" -> l.sortedWith(compareBy<Leg> { it.arr }.thenBy { it.dep })
                        "dur" -> l.sortedWith(compareBy<Leg> { it.dur }.thenBy { it.dep })
                        else -> l.sortedWith(compareBy<Leg> { it.dep }.thenBy { it.arr })
                    }
                }
                val mapDay = m.mapDay(day)
                val fastest = direct.minOfOrNull { it.dur } ?: 0.0
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            "${od.from?.text ?: ""} → ${od.to?.text ?: ""} · ${fmtOdDate(day, nowDay)}",
                            color = ui.text,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "直达 ${direct.size} 趟" + (if (list.size != direct.size) "，筛选后 ${list.size} 趟" else "") +
                                (if (fastest > 0) "，最快 ${fmtDur(fastest)}" else "") +
                                (if (!mapDay.exact) " · 按 ${m.dates[mapDay.idx].substring(5)}（同星期）推算" else ""),
                            color = ui.muted,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        val goneCount = list.count { it.dep < vm.timeMs }
                        if (goneCount > 0) {
                            Text(
                                "灰色的 $goneCount 趟在地图当前时间（${fmtClock(cst(vm.timeMs).minutes)}）已经开出",
                                color = ui.faint,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SmallButton("直达 ${direct.size}", { vm.setOdResultTab("direct") }, ui, selected = od.resultTab != "transfer", height = 28.dp)
                        SmallButton("中转", { vm.setOdResultTab("transfer") }, ui, selected = od.resultTab == "transfer", height = 28.dp)
                    }
                }
                if (od.resultTab == "transfer") {
                if (od.xferShown) {
                    item {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .background(ui.input)
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                "中转方案 · 换乘一次" + (od.xfer?.let { "（${it.size} 个）" } ?: ""),
                                color = ui.muted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    val xs = od.xfer
                    if (xs == null) {
                        if (od.transferring) item { OdEmpty("正在计算中转方案…", ui) }
                    } else if (xs.isEmpty()) {
                        item { OdEmpty("没有找到换乘一次能到达的方案，可能需要换乘两次以上。", ui) }
                    } else {
                        val hasSameStation = xs.any { it.x == it.y }
                        val fastest = xs.minOfOrNull { it.dur }
                        item {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                SmallButton("全部", { vm.setOdXferSame(false) }, ui, selected = !od.xferSameStation, height = 26.dp)
                                SmallButton(
                                    "同站换乘",
                                    { vm.setOdXferSame(true) },
                                    ui,
                                    selected = od.xferSameStation,
                                    enabled = hasSameStation,
                                    height = 26.dp,
                                )
                                val sorts = listOf("dep" to "出发早", "arr" to "到达早", "dur" to "耗时短")
                                for ((k, n) in sorts) {
                                    SmallButton(n, { vm.setOdXferSort(k) }, ui, selected = od.xferSort == k, height = 26.dp)
                                }
                            }
                        }
                        val shown = xs
                            .filter { !od.xferSameStation || it.x == it.y }
                            .let { list ->
                                when (od.xferSort) {
                                    "arr" -> list.sortedWith(compareBy<TransferOption> { it.arr }.thenBy { it.dep })
                                    "dur" -> list.sortedWith(compareBy<TransferOption> { it.dur }.thenBy { it.dep })
                                    else -> list.sortedWith(compareBy<TransferOption> { it.dep }.thenBy { it.arr })
                                }
                            }
                        if (shown.isEmpty()) {
                            item { OdEmpty("没有同站换乘方案，切换到“全部”可查看同城换站方案。", ui) }
                        } else {
                            itemsIndexed(shown) { _, o ->
                                OdTransferRow(
                                    o = o,
                                    baseDay = day,
                                    now = vm.timeMs,
                                    theme = theme,
                                    ui = ui,
                                    model = m,
                                    fastest = fastest == o.dur,
                                    journeySubscribed = vm.journeyFor(o) != null,
                                    onSubscribeJourney = { vm.subscribeJourney(o) },
                                    onShareJourney = { ShareCard.shareTransfer(context, vm, o) },
                                    onClick = { onPickLeg(it) },
                                )
                            }
                        }
                    }
                } else {
                    item {
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            SmallButton("查看中转方案", { vm.showTransfers() }, ui)
                        }
                    }
                }
                } else {
                    if (list.isEmpty()) {
                        item { OdEmpty(if (direct.isEmpty()) "这一天没有直达车次。" else "没有符合筛选条件的车次。", ui) }
                    }
                itemsIndexed(list) { _, leg -> OdLegRow(leg, day, vm.timeMs, theme, ui, m) { onPickLeg(leg) } }
                }

                item {
                    Text(
                        "时刻来自 12306（${m.dates.first().substring(5)} ~ ${m.dates.last().substring(5)}），仅供参考；余票和票价请以 12306 为准。点车次可在地图上查看。",
                        color = ui.faint,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            } else if (!od.loading) {
                item {
                    OdEmpty(
                        "输入出发地和目的地。输入城市名（如“北京”）会查该城市的全部车站，输入车站名（如“北京南站”）只查这一站；支持拼音和简拼。",
                        ui,
                    )
                }
            }
        }
    }

    if (picker != null) {
        PlacePickerDialog(
            title = if (picker == 0) "选择出发地" else "选择到达地",
            vm = vm,
            ui = ui,
            onPick = { p ->
                vm.setOdPlace(picker!!, p)
                picker = null
            },
            onDismiss = { picker = null },
        )
    }
}

@Composable
private fun PlaceField(label: String, value: String, hint: String, ui: UiColors, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(ui.input)
            .border(1.dp, ui.border, RoundedCornerShape(8.dp))
            .clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = ui.faint, fontSize = 11.sp, modifier = Modifier.width(40.dp).padding(start = 10.dp))
        Text(
            if (value.isEmpty()) hint else value,
            color = if (value.isEmpty()) ui.faint else ui.text,
            fontSize = 12.sp,
            fontWeight = if (value.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
    }
}

@Composable
private fun OdEmpty(text: String, ui: UiColors) {
    Text(text, color = ui.muted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(14.dp))
}

@Composable
private fun OdLegRow(leg: Leg, baseDay: Int, now: Long, theme: RpTheme, ui: UiColors, model: Model, onClick: () -> Unit) {
    val t = leg.t
    val d0 = dayStartMs(baseDay)
    val from = model.stations[t.st[leg.ka]].name
    val to = model.stations[t.st[leg.kb]].name
    val via = leg.kb - leg.ka - 1
    val meta = listOfNotNull(
        TRAIN_CLASS_NAMES[t.cls],
        if (via > 0) "经停 $via 站" else "中途不停",
        leg.km?.let { "${it.roundToInt()} km" },
        if (t.codes.contains('/')) "车次 ${t.codes}" else null,
        if (t.days.count { it } < t.days.size) "非每日开行" else null,
    ).joinToString(" · ")
    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (leg.dep < now) 0.45f else 1f)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(56.dp)) { TrainBadge(t.code, t.cls, theme, ui) }
            Column(Modifier.weight(1f)) {
                Text(hmOf(leg.dep), color = ui.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(from, color = ui.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(fmtDur(leg.dur), color = ui.faint, fontSize = 10.sp, maxLines = 1)
                Text("———→", color = ui.faint, fontSize = 10.sp, maxLines = 1)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(hmOf(leg.arr) + plusDay(leg.arr, d0), color = ui.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(to, color = ui.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(meta, color = ui.faint, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 60.dp, top = 2.dp))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border.copy(alpha = 0.6f)))
}

@Composable
private fun OdTransferRow(
    o: TransferOption,
    baseDay: Int,
    now: Long,
    theme: RpTheme,
    ui: UiColors,
    model: Model,
    fastest: Boolean,
    journeySubscribed: Boolean,
    onSubscribeJourney: () -> Unit,
    onShareJourney: () -> Unit,
    onClick: (Leg) -> Unit,
) {
    val d0 = dayStartMs(baseDay)
    val xName = model.stations[o.x].name
    val yName = model.stations[o.y].name
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${hmOf(o.dep)} → ${hmOf(o.arr)}${plusDay(o.arr, d0)}",
                color = ui.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (fastest) {
                Text("最快", color = ui.accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 6.dp))
            }
            Text("全程 ${fmtDur(o.dur)}", color = ui.muted, fontSize = 11.sp)
            Spacer(Modifier.width(8.dp))
            val past = o.arr < now
            Text(
                if (past) "已结束" else if (journeySubscribed) "已订阅" else "订阅全程",
                color = if (past || journeySubscribed) ui.muted else ui.accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = !past && !journeySubscribed) { onSubscribeJourney() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                "分享",
                color = ui.accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onShareJourney() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        val stage: StationPosition? = when {
            now < o.dep || now >= o.arr -> null
            now < o.a.arr -> stationPosition(
                model, o.a.t, o.a.day, o.a.ka, o.a.kb, o.a.dep, o.a.arr, now,
            )
            now < o.b.dep -> {
                val arrived = model.stations[o.a.t.st[o.a.kb]].name
                val nextPos = stationPosition(
                    model, o.b.t, o.b.day, o.b.ka, o.b.kb, o.b.dep, o.b.arr, now,
                )
                StationPosition(arrived, if (o.x != o.y) yName else nextPos?.next)
            }
            else -> stationPosition(
                model, o.b.t, o.b.day, o.b.ka, o.b.kb, o.b.dep, o.b.arr, now,
            )
        }
        if (stage != null) {
            Text(
                "当前：${stage.current} · 下一站：${stage.next ?: "—"}",
                color = ui.ok,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        TransferLegRow(o.a, o.x, o.y, baseDay, now, theme, ui, model, "第一程", onClick)
        val arrive = hmOf(o.a.arr) + plusDay(o.a.arr, d0)
        val depart = hmOf(o.b.dep) + plusDay(o.b.dep, d0)
        Text(
            if (o.x == o.y) {
                "在 $xName 换乘 · $arrive 到 · $depart 开 · 等待 ${fmtDur(o.wait)}"
            } else {
                "$xName 下车（$arrive 到），换到同城 $yName（$depart 开）· 等待 ${fmtDur(o.wait)}"
            },
            color = ui.accent2,
            fontSize = 11.sp,
            modifier = Modifier.padding(start = 72.dp, top = 1.dp, bottom = 1.dp, end = 12.dp),
        )
        TransferLegRow(o.b, o.x, o.y, baseDay, now, theme, ui, model, "第二程", onClick)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border.copy(alpha = 0.6f)))
}

@Composable
private fun TransferLegRow(
    leg: Leg,
    x: Int,
    y: Int,
    baseDay: Int,
    now: Long,
    theme: RpTheme,
    ui: UiColors,
    model: Model,
    label: String,
    onClick: (Leg) -> Unit,
) {
    val t = leg.t
    val d0 = dayStartMs(baseDay)
    val from = model.stations[t.st[leg.ka]].name
    val to = model.stations[t.st[leg.kb]].name
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (leg.dep < now) 0.45f else 1f)
            .clickable { onClick(leg) }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrainBadge(t.code, t.cls, theme, ui)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "${hmOf(leg.dep)}${plusDay(leg.dep, d0)} $from → ${hmOf(leg.arr)}${plusDay(leg.arr, d0)} $to",
                color = ui.text,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "$label · ${TRAIN_CLASS_NAMES[t.cls] ?: "旅客列车"} · 经停 ${leg.kb - leg.ka - 1} 站",
                color = ui.faint,
                fontSize = 10.sp,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlacePickerDialog(title: String, vm: RailwayViewModel, ui: UiColors, onPick: (Place) -> Unit, onDismiss: () -> Unit) {
    val m = vm.model ?: return
    var query by remember { mutableStateOf("") }
    val candidates = remember(query) { m.placeCandidates(query, 12) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val close = {
        keyboard?.hide()
        onDismiss()
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(120)
        runCatching { focus.requestFocus() }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            shape = RoundedCornerShape(14.dp),
            color = ui.cardSolid,
            border = androidx.compose.foundation.BorderStroke(1.dp, ui.border),
            shadowElevation = 12.dp,
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = ui.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Box(Modifier.size(28.dp).clickable { close() }, contentAlignment = Alignment.Center) {
                        Text("×", color = ui.muted, fontSize = 20.sp)
                    }
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = ui.text, fontSize = 14.sp),
                    cursorBrush = SolidColor(ui.accent),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                        candidates.firstOrNull()?.let {
                            keyboard?.hide()
                            onPick(it.first)
                        }
                    }),
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ui.input)
                        .border(1.dp, ui.border, RoundedCornerShape(8.dp))
                        .focusRequester(focus)
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    decorationBox = { inner ->
                        Box {
                            if (query.isEmpty()) Text("车站、城市或拼音首字母", color = ui.faint, fontSize = 13.sp)
                            inner()
                        }
                    },
                )
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp).padding(top = 6.dp)) {
                    itemsIndexed(candidates, key = { i, p -> "${p.first.key}-$i" }) { _, (p, _) ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    keyboard?.hide()
                                    onPick(p)
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                        ) {
                            Text(p.text, color = ui.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            val desc = if (p.type == "city") {
                                "全部 ${p.set.size} 个车站：" + p.set.take(5).joinToString("、") { m.stations[it].name } + (if (p.set.size > 5) "…" else "")
                            } else {
                                val s = m.stations[p.set.first()]
                                listOfNotNull(s.city.ifEmpty { null }, s.tele.ifEmpty { null }, "日均 ${s.rank} 趟").joinToString(" · ")
                            }
                            Text(desc, color = ui.muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (candidates.isEmpty()) {
                        item { Text("没有找到这个车站或城市", color = ui.muted, fontSize = 12.sp, modifier = Modifier.padding(10.dp)) }
                    }
                }
            }
        }
    }
}

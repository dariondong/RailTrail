package dev.dariondong.railtrail.ui

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.dariondong.railtrail.data.Model
import dev.dariondong.railtrail.util.WEEKDAYS
import dev.dariondong.railtrail.util.cst
import dev.dariondong.railtrail.util.dateOfDayNum
import dev.dariondong.railtrail.util.dayNumOf
import dev.dariondong.railtrail.util.dayStartMs
import dev.dariondong.railtrail.util.fmtClock
import dev.dariondong.railtrail.util.fmtDur
import java.text.NumberFormat
import java.time.LocalDate
import kotlin.math.abs

private val SPEEDS = listOf(1, 10, 60, 300, 1200, 3600)

private fun speedLabel(s: Int): String = when (s) {
    1 -> "1×"
    10 -> "10×"
    60 -> "1分/秒"
    300 -> "5分/秒"
    1200 -> "20分/秒"
    3600 -> "1时/秒"
    else -> "${s}×"
}

private fun countFormat(n: Int): String = NumberFormat.getIntegerInstance().format(n)

enum class AppTab(val label: String) {
    HOME("首页"),
    MAP("全景"),
    OD("站到站"),
    ME("我的"),
}

@Composable
fun RootScreen(vm: RailwayViewModel) {
    val ui = uiColors(vm.theme)
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    DisposableEffect(vm.theme) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val c = WindowCompat.getInsetsController(window, view)
            c.isAppearanceLightStatusBars = vm.theme == RpTheme.LIGHT
            c.isAppearanceLightNavigationBars = vm.theme == RpTheme.LIGHT
        }
        onDispose { }
    }
    var showAbout by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var tab by remember { mutableStateOf(AppTab.HOME) }

    val onQueryChange: (String) -> Unit = { q ->
        query = q
        searchOpen = q.isNotBlank()
    }
    val handlePick: (SearchItem) -> Unit = { item ->
        focusManager.clearFocus()
        searchOpen = false
        when (item) {
            is SearchItem.SearchTrain -> {
                vm.selectTrain(item.t)
                query = item.t.code
                tab = AppTab.MAP
            }
            is SearchItem.SearchStation -> {
                vm.selectStation(item.s.i)
                query = item.s.name
                tab = AppTab.MAP
            }
            is SearchItem.SearchOd -> {
                query = ""
                vm.openOdPanel()
                vm.setOdPlace(0, item.a)
                vm.setOdPlace(1, item.b)
                tab = AppTab.OD
            }
        }
    }

    LaunchedEffect(tab) {
        vm.updateMapActive(tab == AppTab.MAP)
    }

    val mapPanelOpen = tab == AppTab.MAP &&
        (vm.selectedTrain != null || vm.selectedStation != null || vm.od.open)
    BackHandler(enabled = searchOpen || mapPanelOpen || tab != AppTab.HOME || query.isNotBlank()) {
        when {
            searchOpen -> searchOpen = false
            mapPanelOpen -> vm.clearSelection()
            tab != AppTab.HOME -> tab = AppTab.HOME
            query.isNotBlank() -> query = ""
        }
    }

    Box(Modifier.fillMaxSize().background(ui.background)) {
        if (vm.loading) {
            LoadingScreen(vm, ui)
        } else if (vm.error != null) {
            ErrorScreen(vm, ui)
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            val forward = targetState.ordinal > initialState.ordinal
                            (
                                fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { full ->
                                        if (forward) full / 8 else -full / 8
                                    }
                            ).togetherWith(
                                fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                                    slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { full ->
                                        if (forward) -full / 10 else full / 10
                                    }
                            )
                        },
                        label = "tab-content",
                        modifier = Modifier.fillMaxSize(),
                    ) { current ->
                    when (current) {
                        AppTab.HOME -> HomeTab(
                            vm = vm,
                            ui = ui,
                            query = query,
                            onQueryChange = onQueryChange,
                            searchOpen = searchOpen,
                            onSearchOpenChange = { searchOpen = it },
                            onPickSearch = handlePick,
                            onOpenMap = {
                                vm.hideOdOverlay()
                                tab = AppTab.MAP
                            },
                            onOpenProfile = { tab = AppTab.ME },
                            modifier = Modifier.fillMaxSize(),
                        )
                        AppTab.MAP -> MapTab(
                            vm = vm,
                            ui = ui,
                            query = query,
                            onQueryChange = onQueryChange,
                            searchOpen = searchOpen,
                            onSearchOpenChange = { searchOpen = it },
                            onPickSearch = handlePick,
                            onOpenOd = { tab = AppTab.OD },
                            onOdFromStation = { i ->
                                vm.odStartFromStation(i)
                                tab = AppTab.OD
                            },
                            onOdToStation = { i ->
                                vm.odEndAtStation(i)
                                tab = AppTab.OD
                            },
                            onAbout = { showAbout = true },
                            modifier = Modifier.fillMaxSize(),
                        )
                        AppTab.OD -> Box(Modifier.fillMaxSize().statusBarsPadding()) {
                            OdPanel(
                                vm = vm,
                                ui = ui,
                                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 8.dp),
                                showClose = false,
                                onPickLeg = { leg ->
                                    vm.pickOdLeg(leg)
                                    query = ""
                                    searchOpen = false
                                    tab = AppTab.MAP
                                },
                            )
                        }
                        AppTab.ME -> MeTab(
                            vm = vm,
                            ui = ui,
                            onAbout = { showAbout = true },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    }
                }
                BottomNav(selected = tab, ui = ui) { newTab ->
                    focusManager.clearFocus()
                    query = ""
                    searchOpen = false
                    if (newTab == AppTab.MAP) vm.hideOdOverlay()
                    tab = newTab
                }
            }
        }
    }

    if (showAbout) {
        AboutDialog(vm, ui) { showAbout = false }
    }
}

@Composable
private fun BottomNav(selected: AppTab, ui: UiColors, onSelect: (AppTab) -> Unit) {
    Surface(color = ui.cardSolid, tonalElevation = 0.dp, shadowElevation = 0.dp) {
        Column {
            Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border))
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (tab in AppTab.entries) {
                    val isSelected = tab == selected
                    val color by animateColorAsState(
                        targetValue = if (isSelected) ui.accent else ui.muted,
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                        label = "nav-color",
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.12f else 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                        label = "nav-scale",
                    )
                    val icon = when (tab) {
                        AppTab.HOME -> Icons.Filled.Home
                        AppTab.MAP -> Icons.Filled.Place
                        AppTab.OD -> Icons.Filled.Search
                        AppTab.ME -> Icons.Filled.Person
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(tab) }
                            .padding(vertical = 6.dp),
                    ) {
                        if (tab == AppTab.OD) {
                            Canvas(Modifier.size(23.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale }) {
                                val sw = 2.dp.toPx()
                                val cap = androidx.compose.ui.graphics.StrokeCap.Round
                                drawLine(color, Offset(size.width * 0.20f, size.height * 0.34f), Offset(size.width * 0.82f, size.height * 0.34f), strokeWidth = sw, cap = cap)
                                drawLine(color, Offset(size.width * 0.66f, size.height * 0.20f), Offset(size.width * 0.82f, size.height * 0.34f), strokeWidth = sw, cap = cap)
                                drawLine(color, Offset(size.width * 0.80f, size.height * 0.66f), Offset(size.width * 0.18f, size.height * 0.66f), strokeWidth = sw, cap = cap)
                                drawLine(color, Offset(size.width * 0.34f, size.height * 0.80f), Offset(size.width * 0.18f, size.height * 0.66f), strokeWidth = sw, cap = cap)
                            }
                        } else {
                            Icon(
                                icon,
                                contentDescription = tab.label,
                                tint = color,
                                modifier = Modifier.size(23.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            tab.label,
                            color = color,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapTab(
    vm: RailwayViewModel,
    ui: UiColors,
    query: String,
    onQueryChange: (String) -> Unit,
    searchOpen: Boolean,
    onSearchOpenChange: (Boolean) -> Unit,
    onPickSearch: (SearchItem) -> Unit,
    onOpenOd: () -> Unit,
    onOdFromStation: (Int) -> Unit,
    onOdToStation: (Int) -> Unit,
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        MapView(vm, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val compact = maxWidth < 720.dp
                val maxH = maxHeight
                val statsWidth by animateDpAsState(
                    targetValue = if (vm.statsExpanded) 260.dp else 178.dp,
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    label = "stats-width",
                )

                val kind = when {
                    vm.selectedTrain != null -> 1
                    vm.selectedStation != null -> 2
                    vm.od.open -> 3
                    else -> 0
                }

                // Keep the map readable: hide the statistics card while a detail
                // sheet is open, exactly like the web version does on phones.
                AnimatedVisibility(
                    visible = kind == 0,
                    enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.92f, animationSpec = tween(200)),
                    exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.92f, animationSpec = tween(160)),
                    modifier = if (compact) {
                        Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 116.dp)
                    } else {
                        Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 16.dp)
                    },
                ) {
                    StatsCard(
                        vm = vm,
                        ui = ui,
                        compact = compact,
                        onAbout = onAbout,
                        modifier = Modifier.width(if (compact) statsWidth else 252.dp),
                    )
                }

                AnimatedContent(
                    targetState = kind,
                    transitionSpec = {
                        (
                            fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                                slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 14 }
                        ).togetherWith(
                            fadeOut(tween(150, easing = FastOutSlowInEasing)) +
                                slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 14 }
                        )
                    },
                    label = "map-panel",
                    modifier = Modifier.fillMaxSize(),
                ) { k ->
                    if (k != 0) {
                        Box(Modifier.fillMaxSize()) {
                            val panelModifier: Modifier = if (compact) {
                                if (k == 3) {
                                    val h = (maxH - 264.dp).coerceAtLeast(240.dp)
                                    Modifier.align(Alignment.TopStart).padding(start = 8.dp, end = 8.dp, top = 96.dp).fillMaxWidth().height(h)
                                } else {
                                    val expanded = k == 1 && vm.trainPanelExpanded
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(start = 8.dp, end = 8.dp, bottom = if (k == 1) 8.dp else 160.dp)
                                        .fillMaxWidth()
                                        .heightIn(max = maxH * when {
                                            k == 1 && expanded -> 0.62f
                                            k == 1 -> 0.42f
                                            else -> 0.50f
                                        })
                                }
                            } else {
                                if (k == 3) {
                                    Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 96.dp).width(420.dp).height((maxH - 260.dp).coerceAtLeast(300.dp))
                                } else {
                                    Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 96.dp).width(380.dp).heightIn(max = (maxH - 260.dp).coerceAtLeast(300.dp))
                                }
                            }
                            when (k) {
                                1 -> TrainPanel(vm, ui, panelModifier)
                                2 -> StationPanel(vm, ui, panelModifier, onOdFrom = onOdFromStation, onOdTo = onOdToStation)
                                3 -> OdPanel(vm, ui, panelModifier)
                            }
                        }
                    }
                }

                // On phones the time bar and the train/station sheet compete for
                // the same bottom space; hide the bar while a sheet is open so the
                // stop timetable is no longer covered.
                if (!(compact && kind == 1)) {
                    TimeBar(
                        vm = vm,
                        ui = ui,
                        compact = compact,
                        modifier = if (compact) {
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)
                        } else {
                            Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 16.dp).widthIn(max = 980.dp).fillMaxWidth()
                        },
                    )
                }

                TopBar(
                    vm = vm,
                    ui = ui,
                    compact = compact,
                    query = query,
                    onQueryChange = onQueryChange,
                    searchOpen = searchOpen,
                    onSearchOpenChange = onSearchOpenChange,
                    onPickSearch = onPickSearch,
                    onOpenOd = onOpenOd,
                    modifier = if (compact) {
                        Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)
                    } else {
                        Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 16.dp).width(404.dp)
                    },
                )
            }
        }
    }
}

@Composable
private fun LoadingScreen(vm: RailwayViewModel, ui: UiColors) {
    Box(Modifier.fillMaxSize().background(ui.background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppLogo(64.dp, ui)
            Spacer(Modifier.height(14.dp))
            Text("RailTrail", color = ui.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(18.dp))
            CircularProgressIndicator(color = ui.accent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(12.dp))
            Text(vm.loadingText, color = ui.muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ErrorScreen(vm: RailwayViewModel, ui: UiColors) {
    Box(Modifier.fillMaxSize().background(ui.background).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("数据加载失败", color = ui.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(vm.error ?: "未知错误", color = ui.muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun TopBar(
    vm: RailwayViewModel,
    ui: UiColors,
    compact: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    searchOpen: Boolean,
    onSearchOpenChange: (Boolean) -> Unit,
    onPickSearch: (SearchItem) -> Unit,
    onOpenOd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val m = vm.model ?: return
    val focusManager = LocalFocusManager.current
    val meta = m.meta
    val range = "${meta.dates.first().substring(5).replace('-', '/')}–${meta.dates.last().substring(5).replace('-', '/')}"
    val badge = "${countFormat(m.trains.size)} 个车次 · 时刻 $range"
    val results = if (query.isNotBlank()) vm.searchAll(query) else emptyList()

    Column(modifier) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ui.card,
            border = BorderStroke(1.dp, ui.border),
            shadowElevation = 8.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                if (!compact) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppLogo(34.dp, ui)
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text("RailTrail", color = ui.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(badge, color = ui.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SearchBox(
                        vm = vm,
                        ui = ui,
                        query = query,
                        onQueryChange = onQueryChange,
                        onSearch = { results.firstOrNull()?.let(onPickSearch) },
                        onFocus = { if (query.isNotBlank()) onSearchOpenChange(true) },
                        height = 38.dp,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    SmallButton(
                        text = "站到站",
                        onClick = {
                            onQueryChange("")
                            focusManager.clearFocus()
                            onOpenOd()
                        },
                        ui = ui,
                        height = 34.dp,
                    )
                }
            }
        }
        if (searchOpen && query.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ui.cardSolid,
                border = BorderStroke(1.dp, ui.border),
                shadowElevation = 10.dp,
            ) {
                SearchResultsPanel(
                    vm = vm,
                    ui = ui,
                    results = results,
                    onPick = { focusManager.clearFocus(); onPickSearch(it) },
                    modifier = Modifier.fillMaxWidth(),
                    limit = 6,
                )
            }
        }
    }
}

@Composable
private fun StatsCard(vm: RailwayViewModel, ui: UiColors, compact: Boolean, onAbout: () -> Unit, modifier: Modifier = Modifier) {
    val m = vm.model ?: return
    val version = vm.frameVersion
    val counts = vm.frame.counts
    val total = vm.frame.n
    val theme = vm.theme
    val expanded = !compact || vm.statsExpanded
    val classes = remember(m) { Model.CLASS_ORDER.filter { c -> m.trains.any { it.cls == c } }.toList() }

    Surface(
        modifier = modifier.animateContentSize(tween(220, easing = FastOutSlowInEasing)),
        shape = RoundedCornerShape(12.dp),
        color = ui.cardSolid,
        border = BorderStroke(1.dp, ui.border),
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.clickable(enabled = compact) { vm.statsExpanded = !vm.statsExpanded },
            ) {
                Text(countFormat(total), color = ui.text, fontSize = if (compact) 18.sp else 26.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Spacer(Modifier.width(5.dp))
                Text("列在途", color = ui.muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 2.dp))
                if (compact) {
                    Spacer(Modifier.weight(1f))
                    Text(if (expanded) "收起 ▴" else "图例 ▾", color = ui.accent, fontSize = 11.sp, modifier = Modifier.padding(start = 16.dp, bottom = 2.dp))
                }
            }
            if (expanded) {
                Spacer(Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    for (row in classes.chunked(2)) {
                        Row(Modifier.fillMaxWidth()) {
                            for (c in row) {
                                ClassFilterRow(
                                    c = c,
                                    count = counts[Model.classIndex(c)],
                                    on = vm.filters[Model.classIndex(c)],
                                    theme = theme,
                                    ui = ui,
                                    modifier = Modifier.weight(1f),
                                    onToggle = { vm.toggleFilter(c) },
                                    onSolo = { vm.soloFilter(c) },
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Box(Modifier.padding(vertical = 7.dp).fillMaxWidth().height(1.dp).background(ui.border))
                if (vm.traffic) {
                    Text("线路日均通过列车（双向合计）", color = ui.muted, fontSize = 11.sp)
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
                        val C = if (theme == RpTheme.DARK) DARK_MAP_COLORS else LIGHT_MAP_COLORS
                        for (i in 0 until 6) {
                            Box(Modifier.weight(1f).fillMaxHeight().background(Color(C.traffic[i])))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        for (t in listOf("0", "40", "200", "400+")) Text(t, color = ui.faint, fontSize = 10.sp)
                    }
                } else {
                    val C = if (theme == RpTheme.DARK) DARK_MAP_COLORS else LIGHT_MAP_COLORS
                    val rows = listOf(0 to "高速铁路", 1 to "快速/城际铁路", 2 to "普速干线", 3 to "普速支线/货运线")
                    for ((cls, name) in rows) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                            Box(Modifier.width(26.dp).height(if (cls < 2) 3.dp else 2.dp).clip(RoundedCornerShape(2.dp)).background(Color(C.rail[cls])))
                            Spacer(Modifier.width(8.dp))
                            Text(name, color = ui.muted, fontSize = 11.sp)
                        }
                    }
                }
                Box(Modifier.padding(vertical = 7.dp).fillMaxWidth().height(1.dp).background(ui.border))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("按车流量着色线路", color = ui.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = vm.traffic,
                        onCheckedChange = { vm.toggleTraffic() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ui.accent,
                            checkedTrackColor = ui.active,
                            uncheckedThumbColor = ui.faint,
                            uncheckedTrackColor = ui.input,
                            uncheckedBorderColor = ui.border,
                        ),
                        modifier = Modifier.height(28.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("显示车次号", color = ui.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = vm.labels,
                        onCheckedChange = { vm.toggleLabels() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ui.accent,
                            checkedTrackColor = ui.active,
                            uncheckedThumbColor = ui.faint,
                            uncheckedTrackColor = ui.input,
                            uncheckedBorderColor = ui.border,
                        ),
                        modifier = Modifier.height(28.dp),
                    )
                }
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        if (theme == RpTheme.DARK) "切换浅色主题" else "切换深色主题",
                        color = ui.accent,
                        fontSize = 11.sp,
                        modifier = Modifier.clickable { vm.toggleTheme() },
                    )
                    Text("关于数据", color = ui.accent, fontSize = 11.sp, modifier = Modifier.clickable { onAbout() })
                }
            }
            if (version == -1) Spacer(Modifier.height(0.dp))
        }
    }
}

@Composable
private fun ClassFilterRow(
    c: Char,
    count: Int,
    on: Boolean,
    theme: RpTheme,
    ui: UiColors,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
    onSolo: () -> Unit,
) {
    Row(
        modifier
            .alpha(if (on) 1f else 0.35f)
            .clip(RoundedCornerShape(6.dp))
            .clickable { onToggle() }
            .padding(vertical = 3.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(Color(trainColor(c, theme))))
        Spacer(Modifier.width(5.dp))
        Text(if (c == 'O') "普客" else "$c ${TRAIN_CLASS_SHORT[c] ?: ""}", color = ui.text, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
        Text(countFormat(count), color = ui.muted, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun TimeBar(vm: RailwayViewModel, ui: UiColors, compact: Boolean, modifier: Modifier = Modifier) {
    val c = cst(vm.timeMs)
    val dayNum = c.dayNum
    val context = LocalContext.current
    val liveNow = vm.live && vm.playing && abs(vm.timeMs - System.currentTimeMillis()) < 5000
    var showSpeeds by remember { mutableStateOf(false) }
    val model = vm.model
    val minDay = remember(model) { model?.dates?.minOfOrNull { dayNumOf(it) } }
    val maxDay = remember(model) { model?.dates?.maxOfOrNull { dayNumOf(it) } }
    val showDatePicker: () -> Unit = {
        val base = cst(vm.timeMs)
        val ld = LocalDate.ofEpochDay(base.dayNum.toLong())
        val dialog = DatePickerDialog(
            context,
            { _, y, mo, dd ->
                val newDay = LocalDate.of(y, mo + 1, dd).toEpochDay().toInt()
                val keepMinutes = cst(vm.timeMs).minutes
                vm.setTime(dayStartMs(newDay) + (keepMinutes * 60000.0).toLong())
            },
            ld.year, ld.monthValue - 1, ld.dayOfMonth
        )
        minDay?.let { dialog.datePicker.minDate = dayStartMs(it) }
        maxDay?.let { dialog.datePicker.maxDate = dayStartMs(it) + 86_400_000L - 1 }
        dialog.show()
    }
    val showTimePicker: () -> Unit = {
        val minutes = cst(vm.timeMs).minutes.toInt()
        TimePickerDialog(
            context,
            { _, h, m ->
                val currentDay = cst(vm.timeMs).dayNum
                vm.setTime(dayStartMs(currentDay) + (h * 60 + m) * 60000L)
            },
            minutes / 60, minutes % 60, true
        ).show()
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = ui.cardSolid,
        border = BorderStroke(1.dp, ui.border),
        shadowElevation = 10.dp,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!compact) {
                    CircleButton("‹‹", ui, onClick = { vm.stepTime(-3600_000L) })
                    Spacer(Modifier.width(6.dp))
                }
                PlayButton(vm, ui)
                if (!compact) {
                    Spacer(Modifier.width(6.dp))
                    CircleButton("››", ui, onClick = { vm.stepTime(3600_000L) })
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            fmtClock(c.minutes, true),
                            color = ui.text,
                            fontSize = if (compact) 19.sp else 22.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.clickable { showTimePicker() },
                        )
                        Text(
                            " ▾",
                            color = ui.muted,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .padding(bottom = if (compact) 3.dp else 4.dp)
                                .clickable { showTimePicker() },
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "‹",
                            color = ui.muted,
                            fontSize = if (compact) 14.sp else 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { vm.stepDay(-1) }
                                .padding(horizontal = 3.dp, vertical = 1.dp),
                        )
                        Text(
                            "${dateOfDayNum(dayNum)} 周${WEEKDAYS[c.weekday]}",
                            color = ui.muted,
                            fontSize = if (compact) 10.sp else 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clickable { showDatePicker() },
                        )
                        Text(
                            "›",
                            color = ui.muted,
                            fontSize = if (compact) 14.sp else 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { vm.stepDay(1) }
                                .padding(horizontal = 3.dp, vertical = 1.dp),
                        )
                    }
                }
                OutlinePill(
                    if (liveNow) "● 实时" else "回到现在",
                    { vm.goLive() },
                    ui,
                    color = if (liveNow) ui.ok else ui.muted,
                )
                if (compact) {
                    Spacer(Modifier.width(5.dp))
                    SmallButton(
                        text = speedLabel(vm.speed) + " ▾",
                        onClick = { showSpeeds = !showSpeeds },
                        ui = ui,
                        selected = showSpeeds,
                        height = 30.dp,
                    )
                }
                if (!compact) {
                    Spacer(Modifier.width(8.dp))
                    SpeedRow(vm, ui, compact = false)
                    Spacer(Modifier.width(8.dp))
                    SmallButton("日期", showDatePicker, ui)
                    SmallButton("时间", showTimePicker, ui)
                }
            }
            AnimatedVisibility(
                visible = compact && showSpeeds,
                enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(160)),
            ) {
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    SpeedRow(vm, ui, compact = true) { showSpeeds = false }
                }
            }
            Slider(
                value = c.minutes.toFloat(),
                onValueChange = { v -> vm.setTime(dayStartMs(dayNum) + (v.toDouble() * 60000.0).toLong()) },
                valueRange = 0f..1440f,
                colors = SliderDefaults.colors(
                    thumbColor = ui.accent,
                    activeTrackColor = ui.accent,
                    inactiveTrackColor = ui.input,
                    activeTickColor = ui.accent,
                    inactiveTickColor = ui.faint,
                ),
                modifier = Modifier.fillMaxWidth().height(32.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (t in listOf("0:00", "6:00", "12:00", "18:00", "24:00")) {
                    Text(t, color = ui.faint, fontSize = if (compact) 9.sp else 10.sp)
                }
            }
        }
    }
}

@Composable
private fun PlayButton(vm: RailwayViewModel, ui: UiColors) {
    val onAccent = if (ui.background.luminance() < 0.5f) Color(0xFF06121F) else Color.White
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(ui.accent)
            .clickable { vm.togglePlay() },
        contentAlignment = Alignment.Center,
    ) {
        if (vm.playing) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(4.dp).height(15.dp).clip(RoundedCornerShape(1.dp)).background(onAccent))
                Box(Modifier.width(4.dp).height(15.dp).clip(RoundedCornerShape(1.dp)).background(onAccent))
            }
        } else {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "播放",
                tint = onAccent,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun CircleButton(text: String, ui: UiColors, onClick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(ui.input)
            .border(1.dp, ui.border, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = ui.text, fontSize = 13.sp)
    }
}

@Composable
private fun SpeedRow(vm: RailwayViewModel, ui: UiColors, compact: Boolean, onPick: () -> Unit = {}) {
    val extra = vm.speed !in SPEEDS
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ui.input)
            .then(if (compact) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (s in SPEEDS) {
            SpeedChip(speedLabel(s), vm.speed == s, ui) {
                vm.changeSpeed(s)
                onPick()
            }
        }
        if (extra) SpeedChip("${vm.speed}×", true, ui) { onPick() }
    }
}

@Composable
private fun SpeedChip(label: String, selected: Boolean, ui: UiColors, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) ui.active else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 7.dp, vertical = 4.dp)
    ) {
        Text(label, color = if (selected) ui.accent else ui.muted, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
private fun AboutDialog(vm: RailwayViewModel, ui: UiColors, onDismiss: () -> Unit) {
    val m = vm.model ?: return
    val meta = m.meta
    val generated = runCatching {
        java.time.Instant.parse(meta.generatedAt)
            .atZone(java.time.ZoneId.of("Asia/Shanghai"))
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    }.getOrElse { meta.generatedAt.take(16).replace('T', ' ') }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = ui.accent) } },
        title = { Text("关于数据", color = ui.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        containerColor = ui.cardSolid,
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                AboutHeading("数据范围", ui)
                Text(
                    "时刻表日期：${meta.dates.first()} ~ ${meta.dates.last()}（共 ${meta.dates.size} 天）；车次 ${countFormat(m.trains.size)} 个，其中可在地图上定位 ${countFormat(meta.counts.drawable)} 个；车站 ${countFormat(m.stations.size)} 个。\n数据生成于 $generated（北京时间）。" +
                        (meta.osmBase?.let { "路网数据时间 ${it.take(10)}。" } ?: ""),
                    color = ui.text, fontSize = 12.sp, lineHeight = 19.sp,
                )
                Text("选择范围之外的日期时，按“同星期几”的时刻推算。", color = ui.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                AboutHeading("列车位置是怎么算的", ui)
                Text(
                    "位置按图定时刻表推算，不是实时 GPS：两站之间沿铁路线的径路插值，并考虑起步加速和进站减速；晚点、停运、临时调整不会反映出来。",
                    color = ui.text, fontSize = 12.sp, lineHeight = 19.sp,
                )
                AboutHeading("数据来源", ui)
                Text(
                    "• 铁路线与车站位置：© OpenStreetMap 贡献者（ODbL）\n• 车次与时刻：中国铁路 12306 公开查询接口\n• 底图：cn-atlas（省界）、Natural Earth（陆地、河湖）、南海断续线",
                    color = ui.text, fontSize = 12.sp, lineHeight = 19.sp,
                )
                AboutHeading("功能", ui)
                Text(
                    "首页可设置常用车站或城市：站内所有当前停靠车辆同时以大卡片列出，显示到/开时刻与距发车倒计时；没有停靠车辆时显示下一辆的到站倒计时。订阅车次大卡片位于常用车站之上，显示当前/下一站和区段进度；还可按 GPS 定位推荐最近车站的待发车次。再往下是接下来从该站出发的车次和此刻在途列车的车种统计。全景页可查看任意时刻全部旅客列车：拖动时间轴或选择日期时间，支持 1×～3600× 快进播放；搜索车次、车站（支持拼音首字母），查看经停站时刻、当前状态并回放全程；点击车站查看当日经停车次；按线路日均通过列车数着色。站到站页查询直达与换乘方案，中转方案可按同站换乘筛选并按时长排序，可直接订阅整个中转旅程。车次详情可订阅全程或部分区段；主页订阅大卡片显示当前/下一站、到发时刻、区段进度和倒计时，订阅区间可在经停站列表直接点选；未开启实时通知时主页会给出开启入口，Android 通知栏显示常驻进度条，Android 16 上可提升为实时活动/状态栏胶囊；“我的”页可手动联网更新最新车次时刻，也可进入“车迷数据”按车次查历史担当车组、按车组查近期担当车次（数据来自 rail.re）。时间轴支持日期切换与范围限制、精确时间选择、实时与多倍速播放；经停站列表用连续时间线展示已过区段。",
                    color = ui.text, fontSize = 12.sp, lineHeight = 19.sp,
                )
                Text(
                    "应用默认离线运行，不加载在线地图，也不发送任何个人数据；仅在主动点击“检查并更新数据”时联网下载最新时刻表。定位只在本机用于附近推荐，不会上传。",
                    color = ui.muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
    )
}

@Composable
private fun AboutHeading(text: String, ui: UiColors) {
    Text(text, color = ui.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 3.dp))
}

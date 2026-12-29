package dev.dariondong.railwaypanorama.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.dariondong.railwaypanorama.data.Model
import dev.dariondong.railwaypanorama.data.SearchItem
import dev.dariondong.railwaypanorama.util.fmtClock
import dev.dariondong.railwaypanorama.util.fmtDur

@Composable
fun SearchBox(
    vm: RailwayViewModel,
    ui: UiColors,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onFocus: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = TextStyle(color = ui.text, fontSize = 13.sp),
        cursorBrush = SolidColor(ui.accent),
        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocus() },
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ui.input)
                    .border(1.dp, ui.border, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = ui.muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("车次、车站，或“北京到上海”", color = ui.faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
                if (query.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable { onQueryChange("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "清除", tint = ui.muted, modifier = Modifier.size(14.dp))
                    }
                }
            }
        },
    )
}

@Composable
fun SearchResultRow(item: SearchItem, vm: RailwayViewModel, m: Model, ui: UiColors, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (item) {
            is SearchItem.SearchTrain -> {
                val t = item.t
                TrainBadge(t.code, t.cls, vm.theme, ui)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${m.stations[t.st[0]].name} → ${m.stations[t.st[t.n - 1]].name}",
                        color = ui.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${fmtClock(t.dep[0].toDouble())} 开 · ${fmtClock(t.arr[t.n - 1].toDouble())}${plusDayMark(t.arr[t.n - 1])} 到 · 全程 ${fmtDur(t.end - t.start)}",
                        color = ui.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(if (item.todayRuns) "今日开行" else "今日不开", color = ui.muted, fontSize = 10.sp)
            }
            is SearchItem.SearchStation -> {
                val s = item.s
                Column(Modifier.weight(1f)) {
                    Text(s.name, color = ui.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        listOfNotNull(
                            s.city.ifEmpty { null },
                            s.tele.ifEmpty { null },
                            if (s.flag == 2) "位置为推算" else if (s.flag == 0) "无坐标" else null,
                        ).joinToString(" · "),
                        color = ui.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("日均 ${s.rank} 趟", color = ui.muted, fontSize = 10.sp)
            }
            is SearchItem.SearchOd -> {
                Column(Modifier.weight(1f)) {
                    Text("${item.a.text} → ${item.b.text}", color = ui.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("两地之间的直达车次和中转方案", color = ui.muted, fontSize = 11.sp)
                }
                Text("站到站", color = ui.accent, fontSize = 10.sp)
            }
        }
    }
}


@Composable
fun SearchResultsPanel(
    vm: RailwayViewModel,
    ui: UiColors,
    results: List<SearchItem>,
    onPick: (SearchItem) -> Unit,
    modifier: Modifier = Modifier,
    limit: Int = 8,
) {
    val m = vm.model ?: return
    if (results.isEmpty()) {
        Text("没有找到匹配的车次或车站", color = ui.muted, fontSize = 12.sp, modifier = Modifier.padding(14.dp))
        return
    }
    Column(modifier.fillMaxWidth()) {
        results.take(limit).forEachIndexed { idx, item ->
            val type = when (item) {
                is SearchItem.SearchTrain -> "车次"
                is SearchItem.SearchStation -> "车站"
                is SearchItem.SearchOd -> "站到站"
            }
            val prevType = results.take(limit).getOrNull(idx - 1)?.let {
                when (it) {
                    is SearchItem.SearchTrain -> "车次"
                    is SearchItem.SearchStation -> "车站"
                    is SearchItem.SearchOd -> "站到站"
                }
            }
            if (type != prevType) {
                Text(type, color = ui.faint, fontSize = 10.sp, modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 2.dp))
            }
            SearchResultRow(item, vm, m, ui) { onPick(item) }
        }
    }
}

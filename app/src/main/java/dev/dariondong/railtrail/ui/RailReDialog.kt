package dev.dariondong.railtrail.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import dev.dariondong.railtrail.data.RailReApi
import dev.dariondong.railtrail.data.RailReRun

/** Inline recent-assignment line for a train, used in the map search list and train panel. */
@Composable
fun RailReInlineLine(
    trainCode: String,
    ui: UiColors,
    modifier: Modifier = Modifier,
    showEmpty: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    var runs by remember(trainCode) { mutableStateOf<List<RailReRun>?>(null) }
    var failed by remember(trainCode) { mutableStateOf(false) }
    LaunchedEffect(trainCode) {
        if (trainCode.isBlank()) { runs = emptyList(); return@LaunchedEffect }
        delay(250)
        val result = RailReApi.trainHistory(trainCode)
        failed = result.isFailure
        runs = result.getOrNull() ?: emptyList()
    }
    val list = runs
    val text = when {
        list == null && showEmpty -> "近期担当：查询中…"
        list == null -> null
        list.isNotEmpty() -> "近期担当 " + list.take(2).joinToString(" · ") { it.emuNo.orEmpty() }
        failed -> if (showEmpty) "近期担当：查询失败" else null
        showEmpty -> "近期担当：暂无记录"
        else -> null
    }
    if (text != null) {
        var m = modifier
        if (onClick != null) {
            m = m.clip(RoundedCornerShape(6.dp)).clickable { onClick() }.padding(vertical = 2.dp)
        }
        Text(
            text,
            color = if (failed) ui.muted else ui.faint,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = m,
        )
    }
}

@Composable
fun RailReLookupDialog(
    ui: UiColors,
    initialMode: String = "emu",
    initialQuery: String = "",
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(if (initialMode == "train") "train" else "emu") }
    var query by remember { mutableStateOf(initialQuery.trim()) }
    var submitted by remember { mutableStateOf(initialQuery.trim()) }
    var historyTrain by remember { mutableStateOf(if (initialMode == "train") initialQuery.trim() else null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<RailReRun>>(emptyList()) }

    fun switchMode(next: String) {
        mode = next
        query = ""
        submitted = ""
        error = null
        rows = emptyList()
    }

    LaunchedEffect(mode, submitted) {
        val q = submitted.trim()
        if (q.isEmpty()) {
            loading = false
            error = null
            rows = emptyList()
            return@LaunchedEffect
        }
        loading = true
        error = null
        val result = if (mode == "train") RailReApi.trainHistory(q) else RailReApi.emuRuns(q)
        result.onSuccess { rows = it }
            .onFailure { rows = emptyList(); error = it.message ?: it.javaClass.simpleName }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ui.cardSolid,
        title = { Text("车迷数据", color = ui.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SmallButton("按车次", { switchMode("train") }, ui, selected = mode == "train")
                    Spacer(Modifier.width(6.dp))
                    SmallButton("按车组", { switchMode("emu") }, ui, selected = mode == "emu")
                    Spacer(Modifier.weight(1f))
                    Text("数据来自 rail.re", color = ui.faint, fontSize = 10.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it.take(32) },
                        label = { Text(if (mode == "train") "车次，如 G1 / D301" else "车组号，如 CR400AF-2001") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ui.text,
                            unfocusedTextColor = ui.text,
                            focusedLabelColor = ui.accent,
                            unfocusedLabelColor = ui.muted,
                            cursorColor = ui.accent,
                            focusedBorderColor = ui.accent,
                            unfocusedBorderColor = ui.border,
                            focusedContainerColor = ui.input,
                            unfocusedContainerColor = ui.input,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    SmallButton("查询", { submitted = query.trim() }, ui, primary = true, height = 36.dp)
                }
                if (historyTrain != null && mode == "emu") {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "‹ 返回 ${historyTrain} 的历史担当",
                        color = ui.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { mode = "train"; query = historyTrain.orEmpty(); submitted = historyTrain.orEmpty() }
                            .padding(vertical = 3.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                when {
                    loading -> Text("查询中…", color = ui.muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
                    error != null -> Text("查询失败：${error}", color = ui.danger, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
                    rows.isEmpty() && submitted.isBlank() -> Text(
                        if (mode == "train") "输入车次，查看它近期担当过的车组。" else "输入车组号，查看它近期担当过的车次。",
                        color = ui.muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    rows.isEmpty() -> Text("没有查到记录", color = ui.muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
                    else -> {
                        Text(
                            if (mode == "train") "近期担当车组（点车组可继续查它担当的车次）" else "近期担当车次",
                            color = ui.muted,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                            items(rows) { run ->
                                val emu = run.emuNo.orEmpty()
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = mode == "train" && emu.isNotBlank()) {
                                            historyTrain = submitted.trim()
                                            mode = "emu"
                                            query = emu
                                            submitted = emu
                                        }
                                        .padding(vertical = 6.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            run.trainNo.orEmpty().ifBlank { "-" },
                                            color = ui.text,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            run.date.orEmpty(),
                                            color = ui.muted,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        emu.ifBlank { "车组未知" },
                                        color = if (mode == "train") ui.accent else ui.text,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(top = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = ui.accent) }
        },
    )
}

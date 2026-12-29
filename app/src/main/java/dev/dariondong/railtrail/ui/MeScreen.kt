package dev.dariondong.railtrail.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.sp
import dev.dariondong.railtrail.data.Place
import dev.dariondong.railtrail.util.cst
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun nfMe(n: Int): String = NumberFormat.getIntegerInstance().format(n)

@Composable
fun MeTab(
    vm: RailwayViewModel,
    ui: UiColors,
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val m = vm.model ?: return
    val meta = m.meta
    val context = LocalContext.current
    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0.0"
    }
    var picker by remember { mutableStateOf(false) }
    var profileOpen by remember { mutableStateOf(false) }
    var railOpen by remember { mutableStateOf(false) }
    var privacy by remember { mutableStateOf(false) }
    val generated = remember(meta.generatedAt) {
        runCatching {
            Instant.parse(meta.generatedAt)
                .atZone(ZoneId.of("Asia/Shanghai"))
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        }.getOrElse { meta.generatedAt.take(16).replace('T', ' ') }
    }

    LazyColumn(
        modifier = modifier.statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppLogo(44.dp, ui)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("RailTrail", color = ui.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("离线铁路时刻与列车运行地图 · v$version", color = ui.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        item(key = "profile-title") {
            MeSectionTitle("个人资料", ui)
        }
        item(key = "profile") {
            MeCard(ui) {
                Row(
                    Modifier.fillMaxWidth().clickable { profileOpen = true }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UserAvatar(vm, 52.dp, ui)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(vm.profileName, color = ui.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("点击修改名称和头像", color = ui.muted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                    Text("编辑 ›", color = ui.accent, fontSize = 12.sp)
                }
            }
        }

        item(key = "rail-title") {
            MeSectionTitle("车迷数据", ui)
        }
        item(key = "rail") {
            MeCard(ui) {
                MeLinkRow("历史担当 · 车组近期担当（rail.re）", ui) { railOpen = true }
            }
        }

        item(key = "station-title") {
            MeSectionTitle("常用车站", ui)
        }
        item(key = "station") {
            MeCard(ui) {
                Row(
                    Modifier.fillMaxWidth().clickable { picker = true }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            vm.homePlace?.text ?: "未设置",
                            color = ui.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (vm.homePlace == null) "首页用它显示下一趟车" else "首页显示从这里出发的车次",
                            color = ui.muted,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Text("修改 ›", color = ui.accent, fontSize = 12.sp)
                }
                if (vm.homePlace != null) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border.copy(alpha = 0.6f)))
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.updateHomePlace(null) }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("清除常用车站", color = ui.danger, fontSize = 12.sp)
                    }
                }
            }
        }

        item(key = "display-title") {
            MeSectionTitle("外观与显示", ui)
        }
        item(key = "display") {
            MeCard(ui) {
                MeSwitchRow("深色主题", vm.theme == RpTheme.DARK, ui) {
                    vm.toggleTheme()
                }
                MeDivider(ui)
                MeSwitchRow("显示车次号", vm.labels, ui) {
                    vm.toggleLabels()
                }
                MeDivider(ui)
                MeSwitchRow("按车流量着色线路", vm.traffic, ui) {
                    vm.toggleTraffic()
                }
            }
        }

        item(key = "data-title") {
            MeSectionTitle("数据", ui)
        }
        item(key = "data") {
            MeCard(ui) {
                MeInfoRow("时刻表", "${meta.dates.first()} ~ ${meta.dates.last()}\n共 ${meta.dates.size} 天", ui)
                MeDivider(ui)
                MeInfoRow("车次", "${nfMe(m.trains.size)} 个，可定位 ${nfMe(meta.counts.drawable)} 个", ui)
                MeDivider(ui)
                MeInfoRow("车站", "${nfMe(m.stations.size)} 个", ui)
                MeDivider(ui)
                MeInfoRow("路网", "${nfMe(meta.counts.edges)} 段 · ${nfMe(meta.counts.segments)} 条径路", ui)
                MeDivider(ui)
                MeInfoRow("数据生成", "$generated（北京时间）", ui)
                if (!meta.osmBase.isNullOrEmpty()) {
                    MeDivider(ui)
                    MeInfoRow("路网数据", meta.osmBase.take(10), ui)
                }
                MeDivider(ui)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !vm.dataUpdating) { vm.checkForDataUpdate() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (vm.dataUpdating) "正在更新数据" else "检查并更新数据",
                            color = if (vm.dataUpdating) ui.muted else ui.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            vm.dataUpdateMessage.ifBlank { "联网获取最新车次时刻与经停信息" },
                            color = if (vm.dataUpdateMessage.startsWith("更新失败")) ui.danger else ui.muted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (vm.dataUpdating) "更新中…" else "更新 ›",
                        color = if (vm.dataUpdating) ui.muted else ui.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        item(key = "about-title") {
            MeSectionTitle("关于", ui)
        }
        item(key = "about") {
            MeCard(ui) {
                MeLinkRow("关于数据与算法", ui, onAbout)
                MeDivider(ui)
                MeLinkRow("数据来源与许可", ui, onAbout)
                MeDivider(ui)
                MeLinkRow("隐私说明", ui) { privacy = true }
            }
        }

        item(key = "footer") {
            Text(
                "默认离线运行；仅在你点击“检查并更新数据”时联网下载最新时刻表；订阅进度通知需要通知权限。定位只在本机用于“附近推荐”，不会上传。列车位置按图定时刻表推算，不是实时 GPS；晚点、停运和临时调整不会反映。",
                color = ui.faint,
                fontSize = 10.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
            )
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

    if (privacy) {
        AlertDialog(
            onDismissRequest = { privacy = false },
            confirmButton = { TextButton(onClick = { privacy = false }) { Text("知道了", color = ui.accent) } },
            title = { Text("隐私说明", color = ui.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            containerColor = ui.cardSolid,
            text = {
                Column {
                    Text(
                        "路网、车站、车次时刻与底图数据默认内置在 APK 中；只有你在“我的 → 检查并更新数据”主动点击，或使用“车迷数据”查询 rail.re 的历史担当时，应用才会联网。车迷查询只发送你输入的车次或车组号，不携带其他个人信息。通知权限只用于显示订阅车次的进度通知（Android 16 上可提升为实时活动/状态栏胶囊）。",
                        color = ui.text, fontSize = 12.sp, lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "主题、车次号显示、线路着色、常用车站与订阅只保存在本机；应用没有统计 SDK，也不会把搜索、选择或使用记录发送出去。定位仅在本机计算离你最近的车站和车次，不会上传；下载数据时不会携带个人设备或使用信息。",
                        color = ui.text, fontSize = 12.sp, lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "列车位置由时刻表推算；数据版权与来源见“关于数据与算法”。",
                        color = ui.muted, fontSize = 11.sp, lineHeight = 17.sp,
                    )
                }
            },
        )
    }

    if (profileOpen) {
        ProfileDialog(vm, ui, onDismiss = { profileOpen = false })
    }

    if (railOpen) {
        RailReLookupDialog(ui = ui, initialMode = "emu", initialQuery = "", onDismiss = { railOpen = false })
    }
}

@Composable
private fun ProfileDialog(vm: RailwayViewModel, ui: UiColors, onDismiss: () -> Unit) {
    var name by remember(vm.profileName) { mutableStateOf(vm.profileName) }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.updateProfileAvatar(uri)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("个人资料", color = ui.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        containerColor = ui.cardSolid,
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UserAvatar(vm, 64.dp, ui)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        TextButton(onClick = { avatarPicker.launch("image/*") }) {
                            Text("从相册选择头像", color = ui.accent)
                        }
                        if (vm.profileAvatar != null) {
                            TextButton(onClick = { vm.clearProfileAvatar() }) {
                                Text("恢复默认头像", color = ui.muted)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    label = { Text("用户名") },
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
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.updateProfileName(name)
                onDismiss()
            }) { Text("保存", color = ui.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = ui.muted) }
        },
    )
}

@Composable
private fun MeSectionTitle(text: String, ui: UiColors) {
    Text(text, color = ui.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
}

@Composable
private fun MeCard(ui: UiColors, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ui.cardSolid,
        border = BorderStroke(1.dp, ui.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
private fun MeDivider(ui: UiColors) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(ui.border.copy(alpha = 0.6f)))
}

@Composable
private fun MeSwitchRow(label: String, checked: Boolean, ui: UiColors, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onToggle() }.padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = ui.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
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
}

@Composable
private fun MeInfoRow(label: String, value: String, ui: UiColors) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, color = ui.muted, fontSize = 12.sp, modifier = Modifier.width(74.dp))
        Text(value, color = ui.text, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MeLinkRow(label: String, ui: UiColors, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = ui.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text("›", color = ui.muted, fontSize = 15.sp)
    }
}

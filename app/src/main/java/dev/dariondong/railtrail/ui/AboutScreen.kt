package dev.dariondong.railtrail.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun AboutPage(vm: RailwayViewModel, ui: UiColors, onDismiss: () -> Unit) {
    val m = vm.model ?: return
    val meta = m.meta
    val context = LocalContext.current
    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "2.2.0"
    }
    val generated = remember(meta.generatedAt) {
        runCatching {
            Instant.parse(meta.generatedAt)
                .atZone(ZoneId.of("Asia/Shanghai"))
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        }.getOrElse { meta.generatedAt.take(16).replace('T', ' ') }
    }
    val count = remember { NumberFormat.getIntegerInstance() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = ui.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "‹",
                        color = ui.text,
                        fontSize = 28.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onDismiss() }
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                    Text("关于 RailTrail", color = ui.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppLogo(64.dp, ui)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("RailTrail", color = ui.text, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                            Text("v$version · MIT License", color = ui.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                    }

                    AboutSection("数据", ui) {
                        AboutText(
                            "时刻表：${meta.dates.first()} ~ ${meta.dates.last()}（${meta.dates.size} 天）\n" +
                                "车次：${count.format(m.trains.size)} 个（可定位 ${count.format(meta.counts.drawable)} 个）\n" +
                                "车站：${count.format(m.stations.size)} 个\n" +
                                "数据生成：$generated（北京时间）" +
                                (meta.osmBase?.let { "\n路网数据：${it.take(10)}" } ?: ""),
                            ui,
                        )
                        AboutText(
                            "列车位置按图定时刻表推算，不是实时 GPS；晚点、停运和临时调整不会反映。",
                            ui,
                            muted = true,
                        )
                    }

                    AboutSection("数据来源", ui) {
                        AboutLinkRow(
                            title = "车次与时刻",
                            value = "中国铁路 12306 公开查询",
                            url = "https://www.12306.cn",
                            ui = ui,
                        )
                        AboutLinkRow(
                            title = "铁路线与车站位置",
                            value = "OpenStreetMap 贡献者 · ODbL",
                            url = "https://www.openstreetmap.org/copyright",
                            ui = ui,
                        )
                        AboutLinkRow(
                            title = "历史担当",
                            value = "rail.re",
                            url = "https://rail.re",
                            ui = ui,
                        )
                        AboutSourceRow("底图", "Natural Earth、cn-atlas、geojson.cn", ui)
                        AboutLinkRow(
                            title = "数据快照与实现",
                            value = "railway-panorama",
                            url = "https://github.com/linkboyx/railway-panorama",
                            ui = ui,
                        )
                    }

                    AboutSection("权限", ui) {
                        AboutText(
                            "通知：订阅进度\n" +
                                "定位：仅本机附近推荐\n" +
                                "网络：手动更新时刻表、rail.re 查询、应用更新\n" +
                                "安装未知应用：应用内更新\n" +
                                "前台服务：订阅进度",
                            ui,
                        )
                    }

                    AboutSection("隐私", ui) {
                        AboutText(
                            "默认离线；仅手动更新数据、车迷查询、检查应用更新时联网。车迷查询只发送车次或车组号。定位只在本机计算。",
                            ui,
                        )
                    }

                    AboutSection("开源许可", ui) {
                        AboutLinkRow(
                            title = "RailTrail",
                            value = "MIT License",
                            url = "https://github.com/dariondong/RailTrail/blob/main/LICENSE",
                            ui = ui,
                        )
                        AboutText("Kotlin、AndroidX、Jetpack Compose、Gson：Apache-2.0", ui)
                    }

                    AboutSection("项目", ui) {
                        AboutLinkRow("源代码", "github.com/dariondong/RailTrail", "https://github.com/dariondong/RailTrail", ui)
                        AboutLinkRow("版本发布", "GitHub Releases", "https://github.com/dariondong/RailTrail/releases", ui)
                        AboutLinkRow("问题反馈", "GitHub Issues", "https://github.com/dariondong/RailTrail/issues", ui)
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutSection(title: String, ui: UiColors, content: @Composable () -> Unit) {
    Column {
        Text(title, color = ui.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ui.cardSolid,
            border = BorderStroke(1.dp, ui.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) { content() }
        }
    }
}

@Composable
private fun AboutText(text: String, ui: UiColors, muted: Boolean = false) {
    Text(
        text,
        color = if (muted) ui.muted else ui.text,
        fontSize = 12.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

@Composable
private fun AboutLinkRow(title: String, value: String, url: String, ui: UiColors) {
    val uri = LocalUriHandler.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { runCatching { uri.openUri(url) } }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = ui.text, fontSize = 12.sp)
            Text(value, color = ui.muted, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Text("↗", color = ui.accent, fontSize = 14.sp)
    }
}

@Composable
private fun AboutSourceRow(title: String, value: String, ui: UiColors) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = ui.text, fontSize = 12.sp)
            Text(value, color = ui.muted, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

package dev.dariondong.railwaypanorama.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.dariondong.railwaypanorama.data.BoardRow
import dev.dariondong.railwaypanorama.data.Model
import dev.dariondong.railwaypanorama.util.cst
import dev.dariondong.railwaypanorama.util.dayStartMs
import dev.dariondong.railwaypanorama.util.fmtClock

@Composable
fun TrainBadge(code: String, cls: Char, theme: RpTheme, ui: UiColors, big: Boolean = false) {
    val bg = Color(trainColor(cls, theme))
    val fg = if (theme == RpTheme.LIGHT) Color.White else Color(0xFF111111)
    Box(
        Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .padding(horizontal = if (big) 7.dp else 5.dp, vertical = if (big) 2.dp else 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = code,
            color = fg,
            fontSize = if (big) 14.sp else 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
fun SmallButton(
    text: String,
    onClick: () -> Unit,
    ui: UiColors,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    height: Dp = 30.dp,
) {
    val bg = when {
        primary -> ui.accent
        selected -> ui.active
        else -> ui.input
    }
    val fg = when {
        primary -> if (ui.background.luminance() < 0.5f) Color(0xFF06121F) else Color.White
        selected -> ui.accent
        else -> ui.text
    }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = bg,
            contentColor = fg,
            disabledContainerColor = ui.input,
            disabledContentColor = ui.faint,
        ),
        elevation = null,
    ) {
        Text(text = text, fontSize = 12.sp, maxLines = 1, fontWeight = if (primary || selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
fun OutlinePill(text: String, onClick: () -> Unit, ui: UiColors, color: Color = ui.muted, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(ui.input)
            .border(1.dp, ui.border, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, color = color, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
fun PanelHeader(title: String, ui: UiColors, onClose: () -> Unit, badge: (@Composable () -> Unit)? = null, showClose: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (badge != null) {
            badge()
            Spacer(Modifier.width(8.dp))
        }
        Text(
            title,
            color = ui.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (showClose) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center,
            ) {
                Text("×", color = ui.muted, fontSize = 20.sp)
            }
        } else {
            Spacer(Modifier.size(28.dp))
        }
    }
}

fun plusDayMark(min: Int): String = if (min >= 1440) "+${min / 1440}" else ""

fun computeBoardRows(model: Model, stationIndex: Int, dayNum: Int): List<BoardRow> =
    computeBoardRows(model, listOf(stationIndex), dayNum)

fun computeBoardRows(model: Model, stationIndices: Collection<Int>, dayNum: Int): List<BoardRow> {
    val rows = ArrayList<BoardRow>()
    for (stationIndex in stationIndices) {
        for (v in model.stationStops[stationIndex]) {
            val ti = (v shr 20).toInt()
            val k = (v and 0xFFFFF).toInt()
            val t = model.trains[ti]
            for (off in 0..model.maxSpanDays) {
                val d = dayNum - off
                if (!model.runsOnDay(t, d)) continue
                val base = dayStartMs(d)
                val arr = base + t.arr[k] * 60000L
                val dep = base + t.dep[k] * 60000L
                val ref = if (k == 0) dep else arr
                if (cst(ref).dayNum != dayNum) continue
                rows.add(BoardRow(t, k, d, arr, dep, ref, stationIndex))
            }
        }
    }
    rows.sortBy { it.ref }
    return rows
}

@Composable
fun PanelNote(text: String, ui: UiColors) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(ui.input)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(text, color = ui.muted, fontSize = 11.sp, lineHeight = 16.sp)
    }
}

@Composable
fun RowSpacer() {
    Spacer(Modifier.height(6.dp))
}

@Composable
fun MutedText(text: String, ui: UiColors, size: Int = 12, modifier: Modifier = Modifier, maxLines: Int = 3) {
    Text(text, color = ui.muted, fontSize = size.sp, lineHeight = (size + 4).sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
fun TimeText(minutes: Int, ui: UiColors, color: Color = ui.text, size: Int = 12) {
    Text(fmtClock(minutes.toDouble()), color = color, fontSize = size.sp, maxLines = 1)
}

@Composable
fun AppLogo(size: Dp, ui: UiColors) {
    // Exact artwork of the web page's inline SVG logo (viewBox 0 0 64 64).
    Canvas(Modifier.size(size).clip(RoundedCornerShape(size * 14f / 64f)).background(ui.logoBg)) {
        val s = this.size.width / 64f
        val p1 = Path().apply {
            moveTo(10 * s, 46 * s)
            cubicTo(24 * s, 30 * s, 38 * s, 26 * s, 54 * s, 19 * s)
        }
        drawPath(p1, ui.railHsr, style = Stroke(width = 5 * s, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        val p2 = Path().apply {
            moveTo(10 * s, 54 * s)
            cubicTo(26 * s, 42 * s, 40 * s, 40 * s, 54 * s, 33 * s)
        }
        drawPath(p2, ui.muted.copy(alpha = 0.6f), style = Stroke(width = 3 * s, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        drawCircle(Color(0xFFFF4D4F), radius = 7 * s, center = Offset(37 * s, 27 * s))
    }
}


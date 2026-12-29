package dev.dariondong.railtrail.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.widget.Toast
import androidx.core.content.FileProvider
import dev.dariondong.railtrail.R
import dev.dariondong.railtrail.data.Model
import dev.dariondong.railtrail.data.Train
import dev.dariondong.railtrail.util.WEEKDAYS
import dev.dariondong.railtrail.util.dateOfDayNum
import dev.dariondong.railtrail.util.dayStartMs
import dev.dariondong.railtrail.util.fmtClock
import dev.dariondong.railtrail.util.fmtDur
import dev.dariondong.railtrail.util.weekdayOfDayNum
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** Renders a shareable itinerary image without any external design library. */
object ShareCard {
    private const val W = 1080
    private const val H = 1560

    fun share(context: Context, vm: RailwayViewModel) {
        val m = vm.model ?: return
        val t = vm.selectedTrain ?: return
        try {
            val bitmap = render(context, m, t, vm.selectedDay, vm.selectedLeg, vm.timeMs)
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "RailTrail-${t.code}-${dateOfDayNum(vm.selectedDay)}.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            val text = "${t.code} ${m.stations[t.st[0]].name} → ${m.stations[t.st[t.n - 1]].name} · ${dateOfDayNum(vm.selectedDay)}"
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, text)
                clipData = ClipData.newUri(context.contentResolver, "RailTrail", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "分享车次卡片").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(context, "生成分享卡片失败：${e.message ?: e.javaClass.simpleName}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun render(context: Context, m: Model, t: Train, day: Int, leg: IntArray?, now: Long): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = 0xFFEEF2F6.toInt()
        val card = 0xFFFFFFFF.toInt()
        val ink = 0xFF111318.toInt()
        val muted = 0xFF6B7280.toInt()
        val faint = 0xFF9CA3AF.toInt()
        val accent = 0xFF12B7F5.toInt()
        val ok = 0xFF16B364.toInt()
        val line = 0xFFE5E7EB.toInt()
        val clsColor = trainColor(t.cls, RpTheme.LIGHT)
        val S = { k: Int -> m.stations[t.st[k]].name }
        val rel = (now - dayStartMs(day)) / 60000.0
        val span = (t.end - t.start).takeIf { it != 0.0 } ?: 1.0
        val frac = ((rel - t.start) / span).coerceIn(0.0, 1.0)
        val percent = (frac * 100).roundToInt()
        var cur = -1
        var next = -1
        var main: String
        var detail: String
        if (rel < t.start) {
            main = "未发车"
            detail = "${fmtClock(t.dep[0].toDouble())} 从 ${S(0)} 始发"
            next = 0
        } else if (rel > t.end) {
            main = "已到达 ${S(t.n - 1)}"
            detail = "${fmtClock(t.arr[t.n - 1].toDouble())} 到达"
            cur = t.n - 1
        } else {
            var i = 0
            while (i < t.n - 1 && t.arr[i + 1] <= rel) i++
            if (rel <= t.dep[i] || i == t.n - 1) {
                cur = i
                next = minOf(i + 1, t.n - 1)
                main = "停靠 ${S(i)}"
                detail = when (i) {
                    0 -> "${fmtClock(t.dep[i].toDouble())} 发车"
                    t.n - 1 -> "${fmtClock(t.arr[i].toDouble())} 到达终点"
                    else -> "${fmtClock(t.arr[i].toDouble())} 到 · ${fmtClock(t.dep[i].toDouble())} 开"
                }
            } else {
                next = i + 1
                main = "运行中 · ${S(i)} → ${S(next)}"
                val st = m.state(t, rel)
                val left = if (t.dist[next] >= 0 && st != null) max(0.0, (t.dist[next] - st.d) / 1000) else null
                detail = buildString {
                    if (st != null) append("约 ${(st.speed / 5).roundToInt() * 5} km/h")
                    if (left != null) {
                        if (isNotEmpty()) append(" · ")
                        append("距 ${S(next)} ${if (left < 10) String.format("%.1f", left) else left.roundToInt().toString()} km")
                    }
                    if (isNotEmpty()) append(" · ")
                    append("${fmtClock(t.arr[next].toDouble())} 到达")
                }
            }
        }
        val legInfo = if (leg != null) m.leg(t, day, leg[0], leg[1]) else null
        val via = t.n - 2
        val meta = listOfNotNull(
            TRAIN_CLASS_NAMES[t.cls] ?: "旅客列车",
            "全程 ${fmtDur(t.end - t.start)}",
            if (via > 0) "经停 $via 站" else "直达",
            if (t.days.count { it } == m.dates.size) "每日开行" else "非每日开行",
        ).joinToString(" · ")

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
        c.drawColor(bg)
        fill.color = card
        c.drawRoundRect(RectF(40f, 40f, W - 40f, H - 40f), 48f, 48f, fill)

        // Brand
        val logo = context.getDrawable(R.drawable.ic_logo)
        if (logo != null) {
            logo.setBounds(80, 80, 160, 160)
            logo.draw(c)
        } else {
            fill.color = accent
            c.drawRoundRect(RectF(80f, 80f, 160f, 160f), 22f, 22f, fill)
            val brandMark = textPaint(50f, 0xFFFFFFFF.toInt(), bold = true)
            drawCentered(c, "R", 120f, 120f, brandMark)
        }
        c.drawText("RailTrail", 184f, 130f, textPaint(42f, ink, bold = true))
        val tag = textPaint(20f, faint, bold = true)
        tag.textAlign = Paint.Align.RIGHT
        c.drawText("TRAIN CARD", 1000f, 126f, tag)
        stroke.color = line
        stroke.strokeWidth = 2f
        c.drawLine(80f, 200f, 1000f, 200f, stroke)

        // Train badge and title
        fill.color = clsColor
        c.drawRoundRect(RectF(80f, 245f, 340f, 337f), 26f, 26f, fill)
        drawCentered(c, t.code, 210f, 291f, textPaint(48f, 0xFFFFFFFF.toInt(), bold = true))
        c.drawText(TRAIN_CLASS_NAMES[t.cls] ?: "旅客列车", 370f, 286f, textPaint(30f, ink, bold = true))
        c.drawText("${dateOfDayNum(day)} 周${WEEKDAYS[weekdayOfDayNum(day)]}", 370f, 328f, textPaint(24f, muted))

        // Route
        val route = "${S(0)} → ${S(t.n - 1)}"
        val routePaint = textPaint(60f, ink, bold = true)
        fitText(route, routePaint, 920f, 40f)
        c.drawText(route, 80f, 450f, routePaint)
        c.drawText(meta, 80f, 500f, textPaint(24f, muted))
        if (leg != null && legInfo != null) {
            val legLine = "乘车区间：${S(leg[0])} ${fmtClock(t.dep[leg[0]].toDouble())} → ${S(leg[1])} ${fmtClock(t.arr[leg[1]].toDouble())} · ${fmtDur(legInfo.dur)}"
            val legPaint = textPaint(27f, accent)
            fitText(legLine, legPaint, 920f, 20f)
            c.drawText(legLine, 80f, 552f, legPaint)
        }

        // Times
        c.drawText("始发", 80f, 630f, textPaint(22f, faint))
        c.drawText(fmtClock(t.dep[0].toDouble()), 80f, 700f, textPaint(64f, ink, bold = true))
        val startStationPaint = textPaint(28f, muted)
        fitText(S(0), startStationPaint, 400f, 22f)
        c.drawText(S(0), 80f, 744f, startStationPaint)
        val end = textPaint(64f, ink, bold = true)
        end.textAlign = Paint.Align.RIGHT
        c.drawText("终到", 1000f, 630f, textPaint(22f, faint).also { it.textAlign = Paint.Align.RIGHT })
        c.drawText(fmtClock(t.arr[t.n - 1].toDouble()) + plusDayMark(t.arr[t.n - 1]), 1000f, 700f, end)
        val endStationPaint = textPaint(28f, muted)
        endStationPaint.textAlign = Paint.Align.RIGHT
        fitText(S(t.n - 1), endStationPaint, 400f, 22f)
        c.drawText(S(t.n - 1), 1000f, 744f, endStationPaint)

        // Progress
        fill.color = 0xFFE6ECF2.toInt()
        c.drawRoundRect(RectF(80f, 790f, 1000f, 806f), 8f, 8f, fill)
        fill.color = if (rel >= t.start && rel <= t.end) accent else clsColor
        c.drawRoundRect(RectF(80f, 790f, 80f + 920f * frac.toFloat(), 806f), 8f, 8f, fill)
        val pctPaint = textPaint(26f, accent, bold = true)
        pctPaint.textAlign = Paint.Align.RIGHT
        c.drawText("$percent%", 1000f, 776f, pctPaint)
        c.drawText("运行进度", 80f, 776f, textPaint(22f, muted))

        // Status
        c.drawText(main, 80f, 870f, textPaint(34f, ink, bold = true))
        c.drawText(detail, 80f, 914f, textPaint(24f, muted))

        // Stops
        val ids = sortedSetOf<Int>()
        if (t.n <= 5) {
            for (k in 0 until t.n) ids.add(k)
        } else {
            ids.add(0)
            ids.add(t.n - 1)
            if (leg != null) { ids.add(leg[0]); ids.add(leg[1]) }
            if (cur in 0 until t.n) ids.add(cur)
            if (next in 0 until t.n) ids.add(next)
        }
        val stops = if (ids.size <= 5) ids.toList() else {
            val list = ids.toList()
            val middle = list.drop(1).dropLast(1)
            listOf(list.first()) + middle.take(3) + listOf(list.last())
        }
        c.drawText("经停站", 80f, 986f, textPaint(24f, muted))
        val fullPaint = textPaint(22f, faint)
        fullPaint.textAlign = Paint.Align.RIGHT
        c.drawText("全程 ${fmtDur(t.end - t.start)}", 1000f, 986f, fullPaint)
        stroke.color = line
        stroke.strokeWidth = 2f
        c.drawLine(80f, 1004f, 1000f, 1004f, stroke)
        val rowH = 62f
        val firstY = 1056f
        val lastY = firstY + rowH * (stops.size - 1)
        stroke.color = 0xFFD7DEE6.toInt()
        stroke.strokeWidth = 3f
        if (stops.size > 1) c.drawLine(98f, firstY - 8f, 98f, lastY, stroke)
        stops.forEachIndexed { idx, k ->
            val yy = firstY + rowH * idx
            val passed = rel > t.dep[k]
            fill.color = when {
                k == cur || k == next -> accent
                passed -> faint
                else -> 0xFFCBD5E1.toInt()
            }
            c.drawCircle(98f, yy - 8f, 6f, fill)
            val timePaint = textPaint(24f, if (k == cur) accent else muted, bold = k == cur)
            c.drawText(fmtClock((if (k == 0) t.dep[k] else t.arr[k]).toDouble()), 130f, yy, timePaint)
            val namePaint = textPaint(26f, if (k == cur) accent else ink, bold = k == cur)
            val name = ellipsize(S(k), namePaint, 500f)
            c.drawText(name, 290f, yy, namePaint)
            val tagText = when {
                k == 0 -> "始发"
                k == t.n - 1 -> "终到"
                k == cur -> "当前"
                leg != null && k == leg[0] -> "上车"
                leg != null && k == leg[1] -> "下车"
                else -> ""
            }
            if (tagText.isNotEmpty()) {
                val tagPaint = textPaint(22f, if (k == cur) accent else faint, bold = true)
                tagPaint.textAlign = Paint.Align.RIGHT
                c.drawText(tagText, 1000f, yy, tagPaint)
            }
        }

        // Footer
        stroke.color = line
        stroke.strokeWidth = 2f
        c.drawLine(80f, 1380f, 1000f, 1380f, stroke)
        c.drawText("按图定时刻推算 · 数据来自公开时刻表", 80f, 1436f, textPaint(22f, faint))
        val foot = textPaint(24f, muted, bold = true)
        foot.textAlign = Paint.Align.RIGHT
        c.drawText("RailTrail", 1000f, 1436f, foot)
        return bmp
    }

    private fun textPaint(size: Float, color: Int, bold: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        }

    private fun drawCentered(c: Canvas, text: String, cx: Float, cy: Float, paint: Paint) {
        paint.textAlign = Paint.Align.CENTER
        val fm = paint.fontMetrics
        c.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, paint)
    }

    private fun fitText(text: String, paint: Paint, maxWidth: Float, minSize: Float) {
        var size = paint.textSize
        while (size > minSize && paint.measureText(text) > maxWidth) {
            size -= 2f
            paint.textSize = size
        }
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var s = text
        while (s.length > 1 && paint.measureText("$s…") > maxWidth) s = s.dropLast(1)
        return "$s…"
    }

}

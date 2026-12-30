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
import dev.dariondong.railtrail.data.BoardRow
import dev.dariondong.railtrail.data.JourneySubscription
import dev.dariondong.railtrail.data.Model
import dev.dariondong.railtrail.data.Train
import dev.dariondong.railtrail.util.WEEKDAYS
import dev.dariondong.railtrail.util.cst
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
        val day = vm.selectedDay
        try {
            val bitmap = render(context, m, t, day, vm.selectedLeg, vm.timeMs)
            val text = "${t.code} ${m.stations[t.st[0]].name} → ${m.stations[t.st[t.n - 1]].name} · ${dateOfDayNum(day)}"
            send(context, bitmap, "RailTrail-${t.code}-${dateOfDayNum(day)}.png", text)
        } catch (e: Exception) {
            fail(context, e)
        }
    }

    fun shareSubscription(context: Context, vm: RailwayViewModel, sub: dev.dariondong.railtrail.data.TrainSubscription) {
        val m = vm.model ?: return
        val train = m.trains.getOrNull(sub.ti)?.takeIf { it.code == sub.code }
            ?: m.trainByCode[sub.code]?.firstOrNull { it.ti == sub.ti }
            ?: m.trainByCode[sub.code]?.firstOrNull() ?: return
        val leg = if (sub.isFull) null else intArrayOf(sub.startK, sub.endK)
        try {
            val bitmap = render(context, m, train, sub.day, leg, vm.timeMs)
            val text = "${sub.code} ${sub.startStation} → ${sub.endStation} · ${dateOfDayNum(sub.day)}"
            send(context, bitmap, "RailTrail-${sub.code}-${dateOfDayNum(sub.day)}.png", text)
        } catch (e: Exception) {
            fail(context, e)
        }
    }

    fun shareJourney(context: Context, vm: RailwayViewModel, j: JourneySubscription) {
        try {
            val bitmap = renderJourney(context, j, vm.timeMs)
            val date = dateOfDayNum(cst(j.startMs).dayNum)
            val text = "${j.legs.joinToString(" → ") { it.code }} ${j.title} · $date"
            send(context, bitmap, "RailTrail-journey-${j.legs.firstOrNull()?.code ?: "trip"}-$date.png", text)
        } catch (e: Exception) {
            fail(context, e)
        }
    }

    fun shareTransfer(context: Context, vm: RailwayViewModel, o: dev.dariondong.railtrail.data.TransferOption) {
        val m = vm.model ?: return
        val j = JourneySubscription.fromTransfer(m, o) ?: return
        shareJourney(context, vm, j)
    }

    fun shareStation(context: Context, vm: RailwayViewModel, stationIndex: Int) {
        val m = vm.model ?: return
        try {
            val bitmap = renderStation(context, m, stationIndex, vm.timeMs)
            val s = m.stations[stationIndex]
            send(context, bitmap, "RailTrail-${s.name}-${dateOfDayNum(cst(vm.timeMs).dayNum)}.png", "${s.name}站 · ${dateOfDayNum(cst(vm.timeMs).dayNum)}")
        } catch (e: Exception) {
            fail(context, e)
        }
    }

    private fun renderStation(context: Context, m: Model, stationIndex: Int, now: Long): Bitmap {
        val h = 1560
        val bmp = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = 0xFFEEF2F6.toInt()
        val card = 0xFFFFFFFF.toInt()
        val ink = 0xFF111318.toInt()
        val muted = 0xFF6B7280.toInt()
        val faint = 0xFF9CA3AF.toInt()
        val accent = 0xFF12B7F5.toInt()
        val line = 0xFFE5E7EB.toInt()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        c.drawColor(bg)
        fill.color = card
        c.drawRoundRect(RectF(40f, 40f, W - 40f, h - 40f), 48f, 48f, fill)
        val logo = context.getDrawable(R.drawable.ic_logo)
        if (logo != null) {
            logo.setBounds(80, 80, 160, 160)
            logo.draw(c)
        } else {
            fill.color = accent
            c.drawRoundRect(RectF(80f, 80f, 160f, 160f), 22f, 22f, fill)
            drawCentered(c, "R", 120f, 120f, textPaint(50f, 0xFFFFFFFF.toInt(), bold = true))
        }
        c.drawText("RailTrail", 184f, 130f, textPaint(42f, ink, bold = true))
        val tag = textPaint(20f, faint, bold = true)
        tag.textAlign = Paint.Align.RIGHT
        c.drawText("STATION CARD", 1000f, 126f, tag)
        stroke.color = line; stroke.strokeWidth = 2f
        c.drawLine(80f, 200f, 1000f, 200f, stroke)
        val s = m.stations[stationIndex]
        val titlePaint = textPaint(60f, ink, bold = true)
        fitText("${s.name}站", titlePaint, 920f, 34f)
        c.drawText("${s.name}站", 80f, 300f, titlePaint)
        val cstNow = cst(now)
        c.drawText(
            "${dateOfDayNum(cstNow.dayNum)} 周${WEEKDAYS[weekdayOfDayNum(cstNow.dayNum)]} · 接下来",
            80f, 352f, textPaint(26f, muted)
        )
        stroke.color = line; stroke.strokeWidth = 2f
        c.drawLine(80f, 390f, 1000f, 390f, stroke)
        val rows = computeBoardRows(m, listOf(stationIndex), cstNow.dayNum)
            .filter { it.eventMs() >= now - 30 * 60 * 1000L }
            .sortedBy { it.eventMs() }
            .take(12)
        var y = 450f
        for (r in rows) {
            val t = r.t
            val origin = m.stations[t.st[0]].name
            val dest = m.stations[t.st[t.n - 1]].name
            val event = if (r.k == 0) r.dep else r.arr
            c.drawText(fmtClock(cst(event).minutes), 80f, y, textPaint(28f, ink, bold = true))
            fill.color = trainColor(t.cls, RpTheme.LIGHT)
            c.drawRoundRect(RectF(190f, y - 38f, 330f, y + 6f), 14f, 14f, fill)
            drawCentered(c, t.code, 260f, y - 16f, textPaint(24f, 0xFFFFFFFF.toInt(), bold = true))
            val routePaint = textPaint(26f, ink, bold = true)
            fitText("$origin → $dest", routePaint, 500f, 16f)
            c.drawText("$origin → $dest", 350f, y, routePaint)
            c.drawText(
                listOfNotNull(
                    TRAIN_CLASS_NAMES[t.cls],
                    if (r.dwellingAt(now)) "停靠中" else if (r.dep < now) "已开出" else "待发",
                    fmtClock(cst(r.dep).minutes) + " 开",
                ).joinToString(" · "),
                350f, y + 34f, textPaint(20f, muted)
            )
            y += 82f
            if (y > 1360f) break
        }
        if (rows.isEmpty()) {
            c.drawText("当前没有可分享的经停车次", 80f, 480f, textPaint(28f, muted))
        }
        stroke.color = line; stroke.strokeWidth = 2f
        c.drawLine(80f, h - 130f, 1000f, h - 130f, stroke)
        c.drawText("按图定时刻推算 · 数据来自公开时刻表", 80f, h - 78f, textPaint(22f, faint))
        val foot = textPaint(24f, muted, bold = true)
        foot.textAlign = Paint.Align.RIGHT
        c.drawText("RailTrail", 1000f, h - 78f, foot)
        return bmp
    }

    private fun BoardRow.eventMs(): Long = if (k == 0) dep else arr

    private fun BoardRow.dwellingAt(now: Long): Boolean =
        k != t.n - 1 && dep > arr && arr <= now && now < dep

    private fun fail(context: Context, e: Exception): Boolean {
        Toast.makeText(context, "生成分享卡片失败：${e.message ?: e.javaClass.simpleName}", Toast.LENGTH_SHORT).show()
        return false
    }

    private fun send(context: Context, bitmap: Bitmap, fileName: String, text: String) {
        try {
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            val file = File(dir, fileName)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, text)
                clipData = ClipData.newUri(context.contentResolver, "RailTrail", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "分享 RailTrail 卡片").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(context, "生成分享卡片失败：${e.message ?: e.javaClass.simpleName}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderJourney(context: Context, j: JourneySubscription, now: Long): Bitmap {
        val h = 1420
        val bmp = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = 0xFFEEF2F6.toInt()
        val card = 0xFFFFFFFF.toInt()
        val ink = 0xFF111318.toInt()
        val muted = 0xFF6B7280.toInt()
        val faint = 0xFF9CA3AF.toInt()
        val accent = 0xFF12B7F5.toInt()
        val line = 0xFFE5E7EB.toInt()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
        c.drawColor(bg)
        fill.color = card
        c.drawRoundRect(RectF(40f, 40f, W - 40f, h - 40f), 48f, 48f, fill)
        val logo = context.getDrawable(R.drawable.ic_logo)
        if (logo != null) {
            logo.setBounds(80, 80, 160, 160)
            logo.draw(c)
        } else {
            fill.color = accent
            c.drawRoundRect(RectF(80f, 80f, 160f, 160f), 22f, 22f, fill)
            drawCentered(c, "R", 120f, 120f, textPaint(50f, 0xFFFFFFFF.toInt(), bold = true))
        }
        c.drawText("RailTrail", 184f, 130f, textPaint(42f, ink, bold = true))
        val tag = textPaint(20f, faint, bold = true)
        tag.textAlign = Paint.Align.RIGHT
        c.drawText("TRANSFER CARD", 1000f, 126f, tag)
        stroke.color = line
        stroke.strokeWidth = 2f
        c.drawLine(80f, 200f, 1000f, 200f, stroke)
        c.drawText("中转行程", 80f, 254f, textPaint(26f, accent, bold = true))
        val date = "${dateOfDayNum(cst(j.startMs).dayNum)} 周${WEEKDAYS[weekdayOfDayNum(cst(j.startMs).dayNum)]}"
        val datePaint = textPaint(24f, muted)
        datePaint.textAlign = Paint.Align.RIGHT
        c.drawText(date, 1000f, 254f, datePaint)
        val titlePaint = textPaint(56f, ink, bold = true)
        fitText(j.title, titlePaint, 920f, 34f)
        c.drawText(j.title, 80f, 330f, titlePaint)
        val codes = j.legs.joinToString(" → ") { it.code }
        val subtitle = "$codes · 中转 ${j.transferStation}" + if (j.waitMinutes() > 0) " · 停留 ${fmtDur(j.waitMinutes())}" else ""
        val subPaint = textPaint(26f, muted)
        fitText(subtitle, subPaint, 920f, 18f)
        c.drawText(subtitle, 80f, 382f, subPaint)
        val startClock = fmtClock(cst(j.startMs).minutes)
        val endClock = fmtClock(cst(j.endMs).minutes)
        c.drawText(startClock, 80f, 480f, textPaint(62f, ink, bold = true))
        c.drawText(j.startStation, 80f, 520f, textPaint(26f, muted))
        val endPaint = textPaint(62f, ink, bold = true)
        endPaint.textAlign = Paint.Align.RIGHT
        c.drawText(endClock, 1000f, 480f, endPaint)
        val endStation = textPaint(26f, muted)
        endStation.textAlign = Paint.Align.RIGHT
        c.drawText(j.endStation, 1000f, 520f, endStation)
        val frac = j.progress(now).coerceIn(0f, 1f)
        val percent = (frac * 100).roundToInt()
        fill.color = 0xFFE6ECF2.toInt()
        c.drawRoundRect(RectF(80f, 580f, 1000f, 596f), 8f, 8f, fill)
        fill.color = accent
        c.drawRoundRect(RectF(80f, 580f, 80f + 920f * frac, 596f), 8f, 8f, fill)
        val pct = textPaint(26f, accent, bold = true)
        pct.textAlign = Paint.Align.RIGHT
        c.drawText("$percent%", 1000f, 566f, pct)
        c.drawText("运行进度", 80f, 566f, textPaint(22f, muted))
        val activeLeg = j.legs.firstOrNull { now >= it.startMs && now < it.endMs }
        val nextLeg = j.legs.firstOrNull { now < it.startMs }
        val status = when {
            now < j.startMs -> "待发车"
            now >= j.endMs -> "已到达 ${j.endStation}"
            activeLeg != null -> "${activeLeg.code} 运行中 · ${activeLeg.startStation} → ${activeLeg.endStation}"
            nextLeg != null -> "中转 · ${j.transferStation} · 等待 ${fmtDur((nextLeg.startMs - now) / 60000.0)}"
            else -> "运行中"
        }
        c.drawText(status, 80f, 650f, textPaint(32f, ink, bold = true))
        stroke.color = line
        stroke.strokeWidth = 2f
        c.drawLine(80f, 700f, 1000f, 700f, stroke)
        var y = 730f
        j.legs.take(2).forEachIndexed { index, leg ->
            fill.color = 0xFFF5F7FA.toInt()
            c.drawRoundRect(RectF(80f, y, 1000f, y + 160f), 24f, 24f, fill)
            c.drawText(if (index == 0) "第一程" else "第二程", 100f, y + 40f, textPaint(22f, faint, bold = true))
            fill.color = trainColor(leg.cls, RpTheme.LIGHT)
            c.drawRoundRect(RectF(100f, y + 58f, 270f, y + 130f), 18f, 18f, fill)
            drawCentered(c, leg.code, 185f, y + 94f, textPaint(34f, 0xFFFFFFFF.toInt(), bold = true))
            val legTitle = "${leg.startStation} → ${leg.endStation}"
            val legTitlePaint = textPaint(30f, ink, bold = true)
            fitText(legTitle, legTitlePaint, 680f, 20f)
            c.drawText(legTitle, 292f, y + 86f, legTitlePaint)
            c.drawText(
                "${fmtClock(cst(leg.startMs).minutes)} → ${fmtClock(cst(leg.endMs).minutes)} · ${fmtDur((leg.endMs - leg.startMs) / 60000.0)}",
                292f, y + 126f, textPaint(24f, muted)
            )
            y += 180f
            if (index < j.legs.size - 1 && index < 1) {
                c.drawText("中转 ${j.transferStation} · 停留 ${fmtDur(j.waitMinutes())}", 100f, y + 28f, textPaint(24f, accent, bold = true))
                y += 58f
            }
        }
        stroke.color = line
        stroke.strokeWidth = 2f
        c.drawLine(80f, h - 130f, 1000f, h - 130f, stroke)
        c.drawText("按图定时刻推算 · 数据来自公开时刻表", 80f, h - 78f, textPaint(22f, faint))
        val foot = textPaint(24f, muted, bold = true)
        foot.textAlign = Paint.Align.RIGHT
        c.drawText("RailTrail", 1000f, h - 78f, foot)
        return bmp
    }

    private fun render(context: Context, m: Model, t: Train, day: Int, leg: IntArray?, now: Long): Bitmap {
        val shift = 266f
        val height = max(H, 1056 + shift.toInt() + 62 * t.n + 180)
        val bmp = Bitmap.createBitmap(W, height, Bitmap.Config.ARGB_8888)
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
        c.drawRoundRect(RectF(40f, 40f, W - 40f, height - 40f), 48f, 48f, fill)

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

        // 3D train illustration
        val artTop = 590f
        val artHeight = 236f
        fill.color = 0xFFF5F7FA.toInt()
        c.drawRoundRect(RectF(80f, artTop, 1000f, artTop + artHeight), 28f, 28f, fill)
        val trainArt = renderTrain3DBitmap(
            cls = t.cls,
            theme = RpTheme.LIGHT,
            ui = uiColors(RpTheme.LIGHT),
            width = 920,
            height = artHeight.toInt(),
            code = t.code,
        )
        c.drawBitmap(trainArt, 80f, artTop, null)
        trainArt.recycle()

        // Times
        c.drawText("始发", 80f, 630f + shift, textPaint(22f, faint))
        c.drawText(fmtClock(t.dep[0].toDouble()), 80f, 700f + shift, textPaint(64f, ink, bold = true))
        val startStationPaint = textPaint(28f, muted)
        fitText(S(0), startStationPaint, 400f, 22f)
        c.drawText(S(0), 80f, 744f + shift, startStationPaint)
        val end = textPaint(64f, ink, bold = true)
        end.textAlign = Paint.Align.RIGHT
        c.drawText("终到", 1000f, 630f + shift, textPaint(22f, faint).also { it.textAlign = Paint.Align.RIGHT })
        c.drawText(fmtClock(t.arr[t.n - 1].toDouble()) + plusDayMark(t.arr[t.n - 1]), 1000f, 700f + shift, end)
        val endStationPaint = textPaint(28f, muted)
        endStationPaint.textAlign = Paint.Align.RIGHT
        fitText(S(t.n - 1), endStationPaint, 400f, 22f)
        c.drawText(S(t.n - 1), 1000f, 744f + shift, endStationPaint)

        // Progress
        fill.color = 0xFFE6ECF2.toInt()
        c.drawRoundRect(RectF(80f, 790f + shift, 1000f, 806f + shift), 8f, 8f, fill)
        fill.color = if (rel >= t.start && rel <= t.end) accent else clsColor
        c.drawRoundRect(RectF(80f, 790f + shift, 80f + 920f * frac.toFloat(), 806f + shift), 8f, 8f, fill)
        val pctPaint = textPaint(26f, accent, bold = true)
        pctPaint.textAlign = Paint.Align.RIGHT
        c.drawText("$percent%", 1000f, 776f + shift, pctPaint)
        c.drawText("运行进度", 80f, 776f + shift, textPaint(22f, muted))

        // Status
        c.drawText(main, 80f, 870f + shift, textPaint(34f, ink, bold = true))
        c.drawText(detail, 80f, 914f + shift, textPaint(24f, muted))

        // Stops
        val stops = (0 until t.n).toList()
        c.drawText("经停站", 80f, 986f + shift, textPaint(24f, muted))
        val fullPaint = textPaint(22f, faint)
        fullPaint.textAlign = Paint.Align.RIGHT
        c.drawText("全程 ${fmtDur(t.end - t.start)}", 1000f, 986f + shift, fullPaint)
        stroke.color = line
        stroke.strokeWidth = 2f
        c.drawLine(80f, 1004f + shift, 1000f, 1004f + shift, stroke)
        val rowH = 62f
        val firstY = 1056f + shift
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
        c.drawLine(80f, height - 130f, 1000f, height - 130f, stroke)
        c.drawText("按图定时刻推算 · 数据来自公开时刻表", 80f, height - 78f, textPaint(22f, faint))
        val foot = textPaint(24f, muted, bold = true)
        foot.textAlign = Paint.Align.RIGHT
        c.drawText("RailTrail", 1000f, height - 78f, foot)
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

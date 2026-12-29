package dev.dariondong.railwaypanorama.util

import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

const val TZ = 8 * 3600_000L
const val DAY = 86_400_000L
const val RAD = PI / 180.0
private const val R = 6371008.8

fun haversine(lon1: Double, lat1: Double, lon2: Double, lat2: Double): Double {
    val dLat = (lat2 - lat1) * RAD
    val dLon = (lon2 - lon1) * RAD
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(lat1 * RAD) * cos(lat2 * RAD) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * R * asin(min(1.0, sqrt(a)))
}

fun bearing(lon1: Double, lat1: Double, lon2: Double, lat2: Double): Double {
    val y = sin((lon2 - lon1) * RAD) * cos(lat2 * RAD)
    val x = cos(lat1 * RAD) * sin(lat2 * RAD) -
        sin(lat1 * RAD) * cos(lat2 * RAD) * cos((lon2 - lon1) * RAD)
    return (atan2(y, x) / RAD + 360) % 360
}

fun dayNumOf(date: String): Int {
    val (y, m, d) = date.split('-').map { it.toInt() }
    return LocalDate.of(y, m, d).toEpochDay().toInt()
}

fun dateOfDayNum(n: Int): String = LocalDate.ofEpochDay(n.toLong()).toString()

fun dayStartMs(n: Int): Long = n.toLong() * DAY - TZ

fun weekdayOfDayNum(n: Int): Int = LocalDate.ofEpochDay(n.toLong()).dayOfWeek.value % 7

data class Cst(val dayNum: Int, val minutes: Double, val weekday: Int)

fun cst(ms: Long): Cst {
    val local = ms + TZ
    val dayNum = Math.floorDiv(local, DAY).toInt()
    val minutes = (local - dayNum.toLong() * DAY) / 60000.0
    return Cst(dayNum, minutes, weekdayOfDayNum(dayNum))
}

val WEEKDAYS = arrayOf("日", "一", "二", "三", "四", "五", "六")

fun fmtClock(minutes: Double, withSeconds: Boolean = false): String {
    val m = ((minutes % 1440) + 1440) % 1440
    val h = floor(m / 60).toInt()
    val mm = floor(m % 60).toInt()
    val s = floor((m * 60) % 60).toInt()
    return String.format("%02d:%02d", h, mm) + if (withSeconds) String.format(":%02d", s) else ""
}

fun fmtDur(min: Double): String {
    val h = floor(min / 60).toInt()
    val m = (min % 60).roundToInt()
    return if (h > 0) "${h}小时" + if (m > 0) "${m}分" else "" else "${m}分钟"
}

fun fmtDateTime(ms: Long, withSeconds: Boolean = true): String {
    val c = cst(ms)
    return "${dateOfDayNum(c.dayNum)} 星期${WEEKDAYS[c.weekday]} ${fmtClock(c.minutes, withSeconds)}"
}

fun monthDay(date: String): String = date.substring(5).replace('-', '/')

package dev.dariondong.railtrail.data

import dev.dariondong.railtrail.util.dayStartMs
import kotlin.math.max
import kotlin.math.min

data class StationPosition(val current: String, val next: String?)

/** Current/next stop for one leg, clamped to the leg's boarding and alighting stations. */
fun stationPosition(
    m: Model,
    t: Train,
    day: Int,
    startK: Int,
    endK: Int,
    startMs: Long,
    endMs: Long,
    now: Long,
): StationPosition? {
    if (t.n <= 0) return null
    val a = startK.coerceIn(0, t.n - 1)
    val b = endK.coerceIn(0, t.n - 1)
    val lo = min(a, b)
    val hi = max(a, b)
    if (now < startMs) {
        return StationPosition(
            current = m.stations[t.st[a]].name,
            next = if (a < hi) m.stations[t.st[a + 1]].name else null,
        )
    }
    if (now >= endMs) {
        return StationPosition(current = m.stations[t.st[b]].name, next = null)
    }
    val rel = (now - dayStartMs(day)) / 60000.0
    var i = 0
    while (i < t.n - 1 && t.arr[i + 1] <= rel) i++
    val cur = i.coerceIn(lo, hi)
    val next = if (cur < hi) m.stations[t.st[cur + 1]].name else null
    return StationPosition(current = m.stations[t.st[cur]].name, next = next)
}

fun subscriptionPosition(m: Model, sub: TrainSubscription, now: Long): StationPosition? {
    val t = m.trains.getOrNull(sub.ti)?.takeIf { it.code == sub.code }
        ?: m.trainByCode[sub.code]?.firstOrNull { it.ti == sub.ti }
        ?: m.trainByCode[sub.code]?.firstOrNull()
        ?: return null
    return stationPosition(m, t, sub.day, sub.startK, sub.endK, sub.startMs, sub.endMs, now)
}

fun journeyPosition(m: Model, j: JourneySubscription, now: Long): StationPosition? {
    val first = j.legs.firstOrNull() ?: return null
    if (now < j.startMs) {
        return subscriptionPosition(m, first, now)
    }
    if (now >= j.endMs) {
        return StationPosition(current = j.endStation, next = null)
    }
    val active = j.legs.firstOrNull { now >= it.startMs && now < it.endMs }
    if (active != null) {
        return subscriptionPosition(m, active, now)
    }
    val nextLeg = j.legs.firstOrNull { now < it.startMs }
    if (nextLeg != null) {
        val nextPos = subscriptionPosition(m, nextLeg, now)
        val previous = j.legs.lastOrNull { it.endMs <= now }
        val sameStation = nextLeg.startStation == previous?.endStation
        // During a transfer the current station is the arrival station. If the
        // second leg departs elsewhere in the same city, show that as the next
        // station; otherwise show the first stop after the transfer.
        val current = previous?.endStation ?: j.startStation
        val next = if (sameStation) nextPos?.next else nextLeg.startStation
        return StationPosition(current = current, next = next)
    }
    return StationPosition(current = j.endStation, next = null)
}

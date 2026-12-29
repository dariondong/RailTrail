package dev.dariondong.railtrail.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.dariondong.railtrail.util.dayStartMs

/**
 * A subscribed train run with an optional sub-segment.
 *
 * Start/end timestamps are absolute so the notification service can draw a
 * progress bar without loading the 12 MB timetable model.
 */
data class TrainSubscription(
    val id: String = "",
    val ti: Int = 0,
    val code: String = "",
    val cls: Char = 'G',
    val day: Int = 0,
    val startK: Int = 0,
    val endK: Int = 0,
    val totalStops: Int = 0,
    val startStation: String = "",
    val endStation: String = "",
    val origin: String = "",
    val destination: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 0L,
) {
    val isFull: Boolean get() = startK == 0 && endK == totalStops - 1

    fun progress(now: Long): Float {
        val span = (endMs - startMs).coerceAtLeast(1L)
        return ((now - startMs).toDouble() / span).toFloat().coerceIn(0f, 1f)
    }

    fun buildId(): String = "$ti-$day"
}

object SubscriptionStore {
    private const val PREFS = "railtrail_subscriptions"
    private const val KEY = "items"
    private val gson = Gson()
    private val type = object : TypeToken<List<TrainSubscription>>() {}.type

    @Synchronized
    fun load(context: Context): List<TrainSubscription> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return try {
            gson.fromJson<List<TrainSubscription>>(raw, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(context: Context, items: List<TrainSubscription>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, gson.toJson(items, type))
            .apply()
    }

    @Synchronized
    fun upsert(context: Context, sub: TrainSubscription): List<TrainSubscription> {
        val next = load(context).filterNot { it.id == sub.id }.toMutableList()
        next.add(sub)
        next.sortBy { it.startMs }
        save(context, next)
        return next
    }

    @Synchronized
    fun remove(context: Context, id: String): List<TrainSubscription> {
        val next = load(context).filterNot { it.id == id }
        save(context, next)
        return next
    }

    /** Drop runs that ended more than six hours ago; keeps storage bounded. */
    @Synchronized
    fun pruneExpired(context: Context, now: Long): List<TrainSubscription> {
        val all = load(context)
        val next = all.filter { it.endMs > now - 6 * 60 * 60 * 1000L }
        if (next.size != all.size) save(context, next)
        return next
    }

    fun fromTrain(model: Model, t: Train, day: Int, startK: Int, endK: Int): TrainSubscription? {
        if (startK !in 0 until t.n || endK !in 0 until t.n || startK >= endK) return null
        val base = dayStartMs(day)
        val start = base + t.dep[startK] * 60000L
        val end = base + t.arr[endK] * 60000L
        if (end <= start) return null
        val id = "${t.ti}-$day"
        return TrainSubscription(
            id = id,
            ti = t.ti,
            code = t.code,
            cls = t.cls,
            day = day,
            startK = startK,
            endK = endK,
            totalStops = t.n,
            startStation = model.stations[t.st[startK]].name,
            endStation = model.stations[t.st[endK]].name,
            origin = model.stations[t.st[0]].name,
            destination = model.stations[t.st[t.n - 1]].name,
            startMs = start,
            endMs = end,
        )
    }
}

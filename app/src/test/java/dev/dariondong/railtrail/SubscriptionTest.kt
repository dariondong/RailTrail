package dev.dariondong.railtrail

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.dariondong.railtrail.data.TrainSubscription
import org.junit.Assert.assertEquals
import org.junit.Test

class SubscriptionTest {
    @Test
    fun progressIsClampedToJourney() {
        val sub = TrainSubscription(id = "1-2", startMs = 1_000L, endMs = 2_000L)
        assertEquals(0f, sub.progress(0L), 0f)
        assertEquals(0.25f, sub.progress(1_250L), 0.001f)
        assertEquals(1f, sub.progress(9_000L), 0f)
    }

    @Test
    fun segmentIsFullOnlyAtBothEnds() {
        val full = TrainSubscription(startK = 0, endK = 9, totalStops = 10)
        val part = TrainSubscription(startK = 1, endK = 9, totalStops = 10)
        assertEquals(true, full.isFull)
        assertEquals(false, part.isFull)
    }

    @Test
    fun gsonRoundTripPreservesSubscription() {
        val gson = Gson()
        val type = object : TypeToken<List<TrainSubscription>>() {}.type
        val sub = TrainSubscription(
            id = "12-20818",
            ti = 12,
            code = "G1",
            cls = 'G',
            day = 20818,
            startK = 1,
            endK = 5,
            totalStops = 10,
            startStation = "北京南",
            endStation = "济南西",
            origin = "北京南",
            destination = "上海虹桥",
            startMs = 1_900_000_000_000L,
            endMs = 1_900_010_000_000L,
        )
        val json = gson.toJson(listOf(sub), type)
        val back = gson.fromJson<List<TrainSubscription>>(json, type)
        assertEquals(listOf(sub), back)
    }
}

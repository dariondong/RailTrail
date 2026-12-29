package dev.dariondong.railtrail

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
}

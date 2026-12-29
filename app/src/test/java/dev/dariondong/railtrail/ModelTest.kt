package dev.dariondong.railtrail

import dev.dariondong.railtrail.data.DataLoader
import dev.dariondong.railtrail.data.Model
import dev.dariondong.railtrail.util.cst
import dev.dariondong.railtrail.util.dateOfDayNum
import dev.dariondong.railtrail.util.dayNumOf
import dev.dariondong.railtrail.util.dayStartMs
import dev.dariondong.railtrail.util.fmtClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream

class ModelTest {
    private val dataDir: File = listOf(
        File("src/main/assets/data"),
        File("app/src/main/assets/data"),
    ).firstOrNull { it.isDirectory } ?: File("src/main/assets/data")

    private fun load(): Model {
        val open: (String) -> java.io.InputStream = { name ->
            FileInputStream(File(dataDir, name))
        }
        return DataLoader.loadModel(open)
    }

    @Test
    fun countsMatchSnapshot() {
        val m = load()
        assertEquals(m.meta.counts.trains, m.trains.size)
        assertEquals(m.meta.counts.drawable, m.trains.count { it.drawable })
        assertEquals(m.meta.counts.stations, m.stations.size)
        assertEquals(m.meta.counts.edges, m.edges.size)
        assertEquals(m.meta.counts.segments, m.segs.size)
        assertEquals(15, m.dates.size)
        assertEquals(20816, dayNumOf("2026-12-29"))
    }

    @Test
    fun activeRunsAndStatesMatchWebModel() {
        val m = load()
        val t = 1798511400000L // 2026-12-29T10:30:00+08:00
        val runs = ArrayList<Triple<String, Int, Double>>()
        m.forEachActiveRun(t, null) { train, day, rel ->
            runs.add(Triple(train.code, day, rel))
        }
        assertTrue(runs.size > 1000)
        assertEquals("C104", runs[0].first)
        assertEquals(630.0, runs[0].third, 1e-9)

        val c104 = m.trainByCode["C104"]!!.first()
        val s = m.state(c104, 630.0)
        assertNotNull(s)
        assertEquals(113.85887, s!!.lon, 2e-4)
        assertEquals(34.52332, s.lat, 2e-4)
        assertEquals(293.45, s.bearing, 0.05)
        assertEquals(8506.55, s.d, 30.0)
        assertEquals(0, s.i)
        assertEquals(1, s.j)
        assertTrue(s.moving)

        val g2 = m.trainByCode["G2"]!!.first()
        val s2 = m.state(g2, 630.0)
        assertNotNull(s2)
        assertEquals(113.94922, s2!!.lon, 2e-4)
        assertEquals(33.31879, s2.lat, 2e-4)
        assertEquals(307.52, s2.speed, 0.2)
        assertEquals(1291, m.routeCoords(g2).first.size)

        val g1 = m.trainByCode["G1"]!!.first()
        assertNull(m.state(g1, 630.0))
        assertEquals(1294, m.routeCoords(g1).first.size)
    }

    @Test
    fun directAndTransferQueriesMatchWebModel() {
        val m = load()
        val day = dayNumOf("2026-12-29")
        val bj = m.cityStations["北京"]!!.toSet()
        val sh = m.cityStations["上海"]!!.toSet()
        val direct = m.queryDirect(bj, sh, day)
        assertEquals(51, direct.size)
        assertEquals("G501", direct[0].t.code)
        assertEquals(0, direct[0].ka)
        assertEquals(5, direct[0].kb)
        assertEquals(285.0, direct[0].dur, 1e-9)
        assertEquals(1316.02, direct[0].km!!, 0.01)
        assertEquals(dayStartMs(day) + 1798497720000L - dayStartMs(day), direct[0].dep)

        val xfer = m.queryTransfer(bj, sh, day)
        assertEquals(16, xfer.size)
        assertEquals("G539", xfer[0].a.t.code)
        assertEquals("G1493", xfer[0].b.t.code)
        assertEquals(87, xfer[0].x)
        assertEquals(87, xfer[0].y)
        assertEquals(308.0, xfer[0].dur, 1e-9)
    }

    @Test
    fun loadTimingInfo() {
        val t0 = System.nanoTime()
        val m = load()
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("MODEL_LOAD_MS=$ms trains=${m.trains.size} codes=${m.searchCodes.size}")
        assertTrue(m.trains.size > 10000)
    }

    @Test
    fun timeHelpersMatchWebModel() {
        val ms = 1798511400000L
        val c = cst(ms)
        assertEquals(20816, c.dayNum)
        assertEquals(630.0, c.minutes, 1e-9)
        assertEquals("2026-12-29", dateOfDayNum(c.dayNum))
        assertEquals("10:30", fmtClock(c.minutes, false))
        assertEquals("10:30:00", fmtClock(c.minutes, true))
        assertEquals(2, c.weekday) // Tuesday, Sunday=0
    }
}

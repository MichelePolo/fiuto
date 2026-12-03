package app.fiuto.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotTest {
    private val day = 86_400_000L
    private val now = 1_780_000_000_000L
    private fun spot(last: Long?, cycle: Int, d: Double = 100.0, brg: Double = 0.0): Spot {
        val p = Geo.move(LatLon(44.5, 10.5), brg, d)
        return Spot("id$d$brg", "Posto", Category.FUNGHI, p.lat, p.lon, 5.0, now - 30 * day, last, listOfNotNull(last), cycle)
    }

    @Test fun `stati del gemello`() {
        assertEquals(StateKind.NUOVO, statusOf(spot(null, 7), now).k)
        assertEquals("pronto, ultima visita 9 giorni fa", statusOf(spot(now - 9 * day, 7), now).label)
        assertEquals("a riposo, pronto tra 5 giorni", statusOf(spot(now - 2 * day, 7), now).label)
        assertEquals("a riposo, pronto tra 1 giorno", statusOf(spot(now - 6 * day, 7), now).label)
        assertEquals("visitato oggi", statusOf(spot(now - 1000, 0), now).label)
        assertEquals("visitato ieri", statusOf(spot(now - day - 1000, 0), now).label)
    }

    @Test fun `eco - prima i vicini, mai due risposte attaccate`() {
        val here = LatLon(44.5, 10.5)
        val list = rels(listOf(spot(null, 7, 1500.0, 220.0), spot(null, 7, 60.0, 30.0), spot(null, 7, 62.0, 300.0), spot(null, 7, 420.0, 140.0)), here, 0.0)
        assertEquals(listOf(60.0, 62.0, 420.0, 1500.0), list.map { Math.round(it.d).toDouble() })
        val plan = Echo.plan(list)
        for (i in 1 until plan.size) assertTrue(plan[i].at - plan[i - 1].at >= 0.2 - 1e-9)
        assertTrue(plan.all { it.gain in 0.25..1.0 })
        assertTrue(plan.first().at > 0.3)
    }

    @Test fun `angolo relativo rispetto alla direzione in cui punti`() {
        val r = relOf(spot(null, 7, 100.0, 90.0), LatLon(44.5, 10.5), 60.0, now)
        assertEquals(30.0, r.rel, 0.1)
        assertEquals("davanti a destra", Geo.dirWord(r.rel))
    }
}

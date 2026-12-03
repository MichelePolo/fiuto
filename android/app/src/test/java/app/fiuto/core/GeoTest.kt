package app.fiuto.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class GeoTest {
    private val o = LatLon(44.5, 10.5)

    @Test fun `un grado di latitudine vale circa 111 km`() {
        assertEquals(111_195.0, Geo.dist(LatLon(44.0, 10.5), LatLon(45.0, 10.5)), 5.0)
    }

    @Test fun `le rotte cardinali tornano`() {
        assertEquals(0.0, Geo.bearing(o, Geo.move(o, 0.0, 500.0)), 0.01)
        assertEquals(90.0, Geo.bearing(o, Geo.move(o, 90.0, 500.0)), 0.01)
        assertEquals(180.0, Geo.bearing(o, Geo.move(o, 180.0, 500.0)), 0.01)
        assertEquals(270.0, Geo.bearing(o, Geo.move(o, 270.0, 500.0)), 0.01)
    }

    @Test fun `move e dist sono coerenti`() {
        for (brg in listOf(13.0, 77.0, 145.0, 222.0, 333.0)) {
            for (m in listOf(10.0, 420.0, 1500.0, 18_000.0)) {
                val p = Geo.move(o, brg, m)
                assertEquals(m, Geo.dist(o, p), m * 1e-6 + 0.01)
                assertEquals(brg, Geo.bearing(o, p), 0.05)
            }
        }
    }

    @Test fun `norm180 e norm360`() {
        assertEquals(-170.0, Geo.norm180(190.0), 1e-9)
        assertEquals(170.0, Geo.norm180(-190.0), 1e-9)
        assertEquals(0.0, Geo.norm180(720.0), 1e-9)
        assertEquals(350.0, Geo.norm360(-10.0), 1e-9)
    }

    @Test fun `parole per distanza e direzione`() {
        assertEquals("7 m", Geo.fmtDist(7.2))
        assertEquals("425 m", Geo.fmtDist(423.0))
        assertEquals("1,5 km", Geo.fmtDist(1500.0))
        assertEquals("18 km", Geo.fmtDist(18_200.0))
        assertEquals("davanti", Geo.dirWord(5.0))
        assertEquals("a destra", Geo.dirWord(92.0))
        assertEquals("dietro", Geo.dirWord(-178.0))
        assertEquals("davanti a sinistra", Geo.dirWord(-40.0))
        assertEquals("SO", Geo.wind(225.0))
    }

    @Test fun `la scheda entra dal lato giusto`() {
        assertEquals(Side.TOP, Geo.sideOf(10.0))
        assertEquals(Side.RIGHT, Geo.sideOf(90.0))
        assertEquals(Side.LEFT, Geo.sideOf(-60.0))
        assertEquals(Side.BOTTOM, Geo.sideOf(170.0))
        assertEquals(Side.BOTTOM, Geo.sideOf(-150.0))
    }

    /** Matrice dispositivo→mondo (ENU) per un telefono ruotato di [yaw] attorno alla verticale e inclinato di [pitch] in avanti. */
    private fun rot(yawDeg: Double, pitchDeg: Double): FloatArray {
        val y = Geo.rad(yawDeg); val p = Geo.rad(pitchDeg)
        // Rz(-yaw) · Rx(pitch): prima alzo il bordo superiore (pitch), poi giro verso est (yaw orario).
        val cz = cos(-y); val sz = sin(-y); val cx = cos(p); val sx = sin(p)
        val rz = arrayOf(doubleArrayOf(cz, -sz, 0.0), doubleArrayOf(sz, cz, 0.0), doubleArrayOf(0.0, 0.0, 1.0))
        val rx = arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, cx, -sx), doubleArrayOf(0.0, sx, cx))
        val m = FloatArray(9)
        for (i in 0..2) for (j in 0..2) m[i * 3 + j] = (0..2).sumOf { k -> rz[i][k] * rx[k][j] }.toFloat()
        return m
    }

    @Test fun `bussola col telefono piatto segue il bordo superiore`() {
        for (yaw in listOf(0.0, 45.0, 135.0, 270.0)) assertEquals(yaw, Geo.headingFromRotation(rot(yaw, 0.0)), 0.5)
    }

    @Test fun `bussola col telefono in piedi segue il retro`() {
        for (yaw in listOf(0.0, 60.0, 200.0, 315.0)) assertEquals(yaw, Geo.headingFromRotation(rot(yaw, 90.0)), 0.5)
    }

    @Test fun `nessun salto passando da piatto a in piedi`() {
        var prev = Geo.headingFromRotation(rot(100.0, 0.0))
        var p = 0.0
        while (p <= 90.0) {
            val h = Geo.headingFromRotation(rot(100.0, p))
            assertTrue("salto a pitch $p: $prev → $h", kotlin.math.abs(Geo.norm180(h - prev)) < 1.0)
            assertEquals(100.0, h, 0.5)
            prev = h; p += 2.5
        }
    }
}

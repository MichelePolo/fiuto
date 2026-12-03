package app.fiuto.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Un punto sulla Terra, in gradi decimali (WGS84). */
data class LatLon(val lat: Double, val lon: Double)

/** Geometria sulla sfera e parole per dire dove sta una cosa. Port diretto della PWA. */
object Geo {
    const val EARTH = 6_371_000.0

    fun rad(d: Double) = d * PI / 180.0
    fun deg(r: Double) = r * 180.0 / PI

    /** Angolo in (-180, 180]. */
    fun norm180(d: Double): Double = ((d % 360.0) + 540.0) % 360.0 - 180.0

    /** Angolo in [0, 360). */
    fun norm360(d: Double): Double = ((d % 360.0) + 360.0) % 360.0

    /** Distanza in metri (formula dell'haversine). */
    fun dist(a: LatLon, b: LatLon): Double {
        val dp = rad(b.lat - a.lat)
        val dl = rad(b.lon - a.lon)
        val h = sin(dp / 2).let { it * it } + cos(rad(a.lat)) * cos(rad(b.lat)) * sin(dl / 2).let { it * it }
        return 2 * EARTH * asin(min(1.0, sqrt(h)))
    }

    /** Rotta iniziale da [a] a [b]: 0 = nord, senso orario, in gradi. */
    fun bearing(a: LatLon, b: LatLon): Double {
        val p1 = rad(a.lat)
        val p2 = rad(b.lat)
        val dl = rad(b.lon - a.lon)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return norm360(deg(atan2(y, x)))
    }

    /** Il punto che si raggiunge partendo da [a] con rotta [brg] per [m] metri. */
    fun move(a: LatLon, brg: Double, m: Double): LatLon {
        val d = m / EARTH
        val t = rad(brg)
        val p1 = rad(a.lat)
        val l1 = rad(a.lon)
        val p2 = asin(sin(p1) * cos(d) + cos(p1) * sin(d) * cos(t))
        val l2 = l1 + atan2(sin(t) * sin(d) * cos(p1), cos(d) - sin(p1) * sin(p2))
        return LatLon(deg(p2), deg(l2))
    }

    /**
     * Direzione bussola (0 = nord magnetico, senso orario) dalla matrice di rotazione 3x3 di Android
     * (riga per riga, come la riempie SensorManager.getRotationMatrixFromVector: dispositivo → mondo ENU).
     *
     * Telefono piatto: direzione del bordo superiore. Telefono in piedi: direzione del retro, cioè dove
     * guarda la fotocamera. Tra le due pose si passa con continuità, pesando i due vettori con l'inclinazione,
     * così non c'è il salto che la PWA aveva a 60°.
     */
    fun headingFromRotation(r: FloatArray): Double {
        // Colonna 1 = asse y del telefono (bordo superiore) nel mondo; colonna 2 = asse z (esce dallo schermo).
        val topE = r[1].toDouble(); val topN = r[4].toDouble()
        val backE = -r[2].toDouble(); val backN = -r[5].toDouble()
        val flatness = abs(r[8].toDouble())          // 1 = piatto, 0 = in piedi
        val w = ((flatness - 0.35) / 0.4).coerceIn(0.0, 1.0)
        val e = w * topE + (1 - w) * backE
        val n = w * topN + (1 - w) * backN
        if (hypot(e, n) < 1e-6) return 0.0
        return norm360(deg(atan2(e, n)))
    }

    fun fmtDist(d: Double): String = when {
        d < 50 -> "${d.roundToInt()} m"
        d < 1000 -> "${(d / 5).roundToInt() * 5} m"
        d < 10000 -> String.format(java.util.Locale.ITALY, "%.1f km", d / 1000)
        else -> "${(d / 1000).roundToInt()} km"
    }

    private val DIR_WORDS = listOf(
        "davanti", "davanti a destra", "a destra", "dietro a destra",
        "dietro", "dietro a sinistra", "a sinistra", "davanti a sinistra"
    )

    fun dirWord(rel: Double): String = DIR_WORDS[((norm360(rel) / 45.0).roundToInt()) % 8]

    private val WINDS = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
    fun wind(h: Double): String = WINDS[((norm360(h) / 45.0).roundToInt()) % 8]

    /** Da quale lato dello schermo entra la scheda di un posto che sta a [rel] gradi. */
    fun sideOf(rel: Double): Side {
        val a = abs(rel)
        return when {
            a <= 45 -> Side.TOP
            a >= 135 -> Side.BOTTOM
            rel > 0 -> Side.RIGHT
            else -> Side.LEFT
        }
    }
}

enum class Side { TOP, BOTTOM, LEFT, RIGHT }

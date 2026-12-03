package app.fiuto.core

/** Che cosa c'è in un posto. Il timbro sonoro (frequenza e forma d'onda) dice la categoria nell'eco. */
enum class Category(val key: String, val label: String, val cycle: Int, val freq: Double, val wave: Wave) {
    FUNGHI("funghi", "Funghi", 7, 440.00, Wave.SINE),
    TARTUFI("tartufi", "Tartufi", 10, 329.63, Wave.TRIANGLE),
    ERBE("erbe", "Erbe", 14, 523.25, Wave.SINE),
    PESCA("pesca", "Pesca", 3, 587.33, Wave.TRIANGLE),
    ALTRO("altro", "Altro", 0, 392.00, Wave.SQUARE);

    companion object {
        fun of(key: String?): Category = entries.firstOrNull { it.key == key } ?: ALTRO
        fun isKnown(key: String?): Boolean = entries.any { it.key == key }
    }
}

enum class Wave { SINE, TRIANGLE, SQUARE }

/**
 * Un posto: il gemello digitale di un luogo vero. Foto e voce stanno in file accanto al catalogo
 * (vedi SpotStore); qui c'è solo il nome del file.
 */
data class Spot(
    val id: String,
    val name: String,
    val cat: Category,
    val lat: Double,
    val lon: Double,
    val acc: Double?,
    val createdAt: Long,
    val lastVisit: Long?,
    val visits: List<Long>,
    val cycle: Int,
    val photo: String? = null,
    val voice: String? = null,
    val demo: Boolean = false,
) {
    val pos: LatLon get() = LatLon(lat, lon)
}

enum class StateKind { PRONTO, RIPOSO, NUOVO }

data class SpotStatus(val k: StateKind, val label: String)

private const val DAY = 86_400_000L

/** Lo stato del gemello: pronto (è passato il ciclo), a riposo, o mai visitato. */
fun statusOf(sp: Spot, now: Long = System.currentTimeMillis()): SpotStatus {
    val last = sp.lastVisit ?: return SpotStatus(StateKind.NUOVO, "mai visitato")
    val days = Math.floorDiv(now - last, DAY).toInt()
    val ago = when (days) { 0 -> "oggi"; 1 -> "ieri"; else -> "$days giorni fa" }
    val c = sp.cycle
    if (c <= 0) return SpotStatus(StateKind.RIPOSO, "visitato $ago")
    if (days >= c) return SpotStatus(StateKind.PRONTO, "pronto, ultima visita $ago")
    val left = c - days
    return SpotStatus(StateKind.RIPOSO, "a riposo, pronto tra $left " + if (left == 1) "giorno" else "giorni")
}

/** Un posto visto da dove sei: distanza, rotta assoluta e angolo relativo alla direzione in cui punti. */
data class Rel(val sp: Spot, val d: Double, val brg: Double, val rel: Double, val st: SpotStatus)

fun relOf(sp: Spot, from: LatLon, heading: Double, now: Long = System.currentTimeMillis()): Rel {
    val brg = Geo.bearing(from, sp.pos)
    return Rel(sp, Geo.dist(from, sp.pos), brg, Geo.norm180(brg - heading), statusOf(sp, now))
}

fun rels(spots: List<Spot>, from: LatLon?, heading: Double): List<Rel> {
    if (from == null) return emptyList()
    val now = System.currentTimeMillis()
    return spots.map { relOf(it, from, heading, now) }.sortedBy { it.d }
}

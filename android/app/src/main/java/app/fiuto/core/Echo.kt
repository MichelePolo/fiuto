package app.fiuto.core

import kotlin.math.log10
import kotlin.math.max

/** Quando e quanto forte risponde ogni posto all'eco. */
data class EchoSlot(val id: String, val at: Double, val gain: Double)

object Echo {
    /**
     * I posti rispondono in ordine di distanza. Il ritardo cresce col logaritmo dei metri, così 10 m e 2 km
     * stanno nello stesso paio di secondi; tra due risposte passano almeno 200 ms per poterle distinguere.
     * [list] deve essere già ordinata per distanza.
     */
    fun plan(list: List<Rel>): List<EchoSlot> {
        val out = ArrayList<EchoSlot>(list.size)
        var last = 0.12
        for (it in list) {
            var at = 0.3 + 0.5 * log10(1 + it.d / 10)
            if (at < last + 0.2) at = last + 0.2
            last = at
            out += EchoSlot(it.sp.id, at, max(0.25, 1 - 0.2 * log10(1 + it.d / 10)))
        }
        return out
    }
}
